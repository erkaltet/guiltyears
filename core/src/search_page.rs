//! Search-page parsing: one InnerTube search response in, the ordered
//! rows the search screen shows out.
//!
//! This mirrors the semantics the Kotlin parser (`InnertubeParser`)
//! established, because those semantics are load-bearing: browse rows
//! are tested before tracks (an album row carries a "play album"
//! videoId in its overlay), the promoted card shelf leads, music
//! videos belong only to the Videos tab, rows inside an artist's
//! promoted card inherit the card's credit, and duplicates collapse
//! by identity. The shell maps these rows onto its own model and
//! falls back to the Kotlin parser whenever this returns nothing
//! usable, so a shape drift here degrades to the old behaviour
//! instead of an empty search.

use crate::model::ArtistRef;
use serde_json::Value;
use std::collections::HashSet;

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct SearchSong {
    pub video_id: String,
    pub title: String,
    pub artist: String,
    /// The raw artist segment of the subtitle, before fallbacks. The
    /// shell completes unlinked credits from it against what it
    /// already knows (`completeArtistCredits`).
    pub artist_segment: Option<String>,
    pub thumbnail_url: Option<String>,
    pub duration_text: Option<String>,
    pub artist_id: Option<String>,
    pub artists: Vec<ArtistRef>,
    pub album_id: Option<String>,
    pub album_name: Option<String>,
    pub is_video: bool,
    pub is_podcast: bool,
    pub is_explicit: Option<bool>,
    pub set_video_id: Option<String>,
    pub feedback_token: Option<String>,
    /// The signed-in user's own upload; the shell marks it so stream
    /// resolution treats it as private.
    pub private_upload: bool,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct SearchBrowse {
    pub browse_id: String,
    pub title: String,
    pub subtitle: String,
    pub thumbnail_url: Option<String>,
    /// ALBUM / ARTIST / PLAYLIST / OTHER, as the shell's BrowseType.
    pub browse_type: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum SearchRow {
    TopTrack(SearchSong),
    Track(SearchSong),
    Browse(SearchBrowse),
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct SearchPage {
    pub rows: Vec<SearchRow>,
    pub continuation: Option<String>,
}

const TYPE_WORDS: &[&str] = &[
    "song", "video", "album", "single", "ep", "artist", "playlist", "podcast", "episode",
];

/// Parse one search response page. `include_videos` is the dedicated
/// Videos tab: there, only music-video uploads belong, and there is
/// no promoted card.
pub fn parse_search_page(root: &Value, include_videos: bool) -> SearchPage {
    let cards = if include_videos {
        Vec::new()
    } else {
        collect_renderers(root, "musicCardShelfRenderer")
    };
    let top_results: Vec<SearchRow> = cards
        .iter()
        .filter_map(|card| {
            parse_card_song(card)
                .map(SearchRow::TopTrack)
                .or_else(|| parse_card_browse(card).map(SearchRow::Browse))
        })
        .collect();

    // Rows tucked inside an artist's promoted card, paired with the
    // credit that card bills them to. Matched by identity: these are
    // the same renderer objects the walk below already found.
    let mut card_credits: Vec<(*const Value, Credits)> = Vec::new();
    for card in &cards {
        if let Some(credit) = card_shelf_credit(card) {
            for row in collect_renderers(card, "musicResponsiveListItemRenderer") {
                card_credits.push((row as *const Value, credit.clone()));
            }
        }
    }

    let rows = collect_renderers(root, "musicResponsiveListItemRenderer");
    let mut seen: HashSet<String> = HashSet::new();
    let mut parsed: Vec<SearchRow> = Vec::new();
    for result in top_results {
        match &result {
            SearchRow::TopTrack(song) => {
                // The mixed All page stays music-only.
                if !song.is_video && seen.insert(format!("v:{}", song.video_id)) {
                    parsed.push(result);
                }
            }
            SearchRow::Browse(item) => {
                if seen.insert(format!("b:{}", item.browse_id)) {
                    parsed.push(result);
                }
            }
            SearchRow::Track(_) => {}
        }
    }
    for renderer in rows {
        // Browse first: an album row also carries a "play album"
        // videoId in its overlay.
        if let Some(browse) = parse_browse_item(renderer) {
            if seen.insert(format!("b:{}", browse.browse_id)) {
                parsed.push(SearchRow::Browse(browse));
            }
            continue;
        }
        let fallback = card_credits
            .iter()
            .find(|(ptr, _)| std::ptr::eq(*ptr, renderer))
            .map(|(_, credit)| credit.clone())
            .unwrap_or_default();
        if let Some(song) = parse_responsive_item(renderer, &fallback) {
            if song.is_video == include_videos
                && seen.insert(format!("v:{}", song.video_id))
            {
                parsed.push(SearchRow::Track(song));
            }
        }
    }
    SearchPage {
        rows: parsed,
        continuation: continuation_token(root),
    }
}

// ---- JSON navigation helpers (null-safe, never panic) -----------------------

fn o<'a>(v: Option<&'a Value>, key: &str) -> Option<&'a Value> {
    v.and_then(|v| v.get(key)).filter(|v| v.is_object())
}

fn a<'a>(v: Option<&'a Value>, key: &str) -> Option<&'a Vec<Value>> {
    v.and_then(|v| v.get(key)).and_then(Value::as_array)
}

fn s(v: Option<&Value>, key: &str) -> Option<String> {
    match v.and_then(|v| v.get(key)) {
        Some(Value::String(text)) => Some(text.clone()),
        Some(Value::Number(n)) => Some(n.to_string()),
        Some(Value::Bool(b)) => Some(b.to_string()),
        _ => None,
    }
}

/// Depth-first collection of a named renderer, preserving document
/// order (serde_json is built with preserve_order for this).
fn collect_renderers<'a>(root: &'a Value, name: &str) -> Vec<&'a Value> {
    let mut out = Vec::new();
    fn walk<'a>(node: &'a Value, name: &str, out: &mut Vec<&'a Value>) {
        match node {
            Value::Object(map) => {
                if let Some(found) = map.get(name).filter(|v| v.is_object()) {
                    out.push(found);
                }
                for value in map.values() {
                    walk(value, name, out);
                }
            }
            Value::Array(items) => {
                for item in items {
                    walk(item, name, out);
                }
            }
            _ => {}
        }
    }
    walk(root, name, &mut out);
    out
}

fn runs_text(text_obj: Option<&Value>) -> String {
    a(text_obj, "runs")
        .map(|runs| {
            runs.iter()
                .filter_map(|run| s(Some(run), "text"))
                .collect::<String>()
        })
        .unwrap_or_default()
}

fn runs_of(text_obj: Option<&Value>) -> Vec<&Value> {
    a(text_obj, "runs")
        .map(|runs| runs.iter().collect())
        .unwrap_or_default()
}

fn column_text(renderer: &Value, index: usize) -> Option<&Value> {
    let columns = a(Some(renderer), "flexColumns")?;
    let column = columns.get(index)?;
    o(
        o(Some(column), "musicResponsiveListItemFlexColumnRenderer"),
        "text",
    )
}

fn all_column_runs(renderer: &Value) -> Vec<&Value> {
    let mut runs = Vec::new();
    if let Some(columns) = a(Some(renderer), "flexColumns") {
        for column in columns {
            let text = o(
                o(Some(column), "musicResponsiveListItemFlexColumnRenderer"),
                "text",
            );
            runs.extend(runs_of(text));
        }
    }
    runs
}

fn thumbnails(renderer: &Value) -> Option<&Vec<Value>> {
    a(
        o(o(Some(renderer), "thumbnail"), "musicThumbnailRenderer")
            .and_then(|t| t.get("thumbnail")),
        "thumbnails",
    )
}

/// Last thumbnail is the largest, taken exactly as offered; the shell
/// decides the drawn size where the image is drawn.
fn best_thumbnail(renderer: &Value) -> Option<String> {
    thumbnails(renderer)
        .and_then(|thumbs| thumbs.last())
        .and_then(|thumb| s(Some(thumb), "url"))
}

/// Catalogue art is square; a music-video upload's is widescreen.
/// Missing dimensions default to square so a row is never dropped
/// just because the field wasn't present.
fn thumbnail_not_square(renderer: &Value) -> bool {
    let Some(last) = thumbnails(renderer).and_then(|t| t.last()) else {
        return false;
    };
    let dim = |key: &str| {
        last.get(key).and_then(|v| match v {
            Value::Number(n) => n.as_f64(),
            Value::String(text) => text.parse().ok(),
            _ => None,
        })
    };
    match (dim("width"), dim("height")) {
        (Some(w), Some(h)) if w > 0.0 && h > 0.0 => !(0.85..=1.15).contains(&(w / h)),
        _ => false,
    }
}

fn page_type(endpoint: Option<&Value>) -> String {
    s(
        o(
            o(endpoint, "browseEndpointContextSupportedConfigs"),
            "browseEndpointContextMusicConfig",
        ),
        "pageType",
    )
    .unwrap_or_default()
}

fn browse_type(page_type: &str) -> String {
    if page_type.contains("ALBUM") {
        "ALBUM"
    } else if page_type.contains("ARTIST") {
        "ARTIST"
    } else if page_type.contains("PLAYLIST") {
        "PLAYLIST"
    } else {
        "OTHER"
    }
    .to_string()
}

/// `\bvideos?\b`, case-insensitive.
fn contains_video_word(text: &str) -> bool {
    let lower = text.to_lowercase();
    let bytes = lower.as_bytes();
    for needle in ["videos", "video"] {
        let mut from = 0;
        while let Some(rel) = lower[from..].find(needle) {
            let at = from + rel;
            let before_ok = at == 0 || !bytes[at - 1].is_ascii_alphanumeric() && bytes[at - 1] != b'_';
            let after = at + needle.len();
            let after_ok = after >= bytes.len()
                || !bytes[after].is_ascii_alphanumeric() && bytes[after] != b'_';
            if before_ok && after_ok {
                return true;
            }
            from = at + 1;
        }
    }
    false
}

/// `\d+:\d{2}` as a full match, as the Kotlin DURATION regex reads.
fn is_duration(text: &str) -> bool {
    let Some((m, sec)) = text.split_once(':') else {
        return false;
    };
    !m.is_empty()
        && m.bytes().all(|b| b.is_ascii_digit())
        && sec.len() == 2
        && sec.bytes().all(|b| b.is_ascii_digit())
}

/// A counted quantity rather than a name — "12.4M plays", "13 songs".
/// Deliberately narrow: "21 Savage" and "50 Cent" must stay names.
fn is_tally(text: &str) -> bool {
    let lower = text.to_lowercase();
    let number_len = lower
        .char_indices()
        .take_while(|(_, c)| c.is_ascii_digit() || *c == '.' || *c == ',')
        .map(|(i, c)| i + c.len_utf8())
        .last()
        .unwrap_or(0);
    if !lower[..number_len].bytes().any(|b| b.is_ascii_digit()) {
        return false;
    }
    let after_number = &lower[number_len..];
    let had_space = after_number.starts_with(char::is_whitespace);
    let mut rest = after_number.trim_start();
    // Optional magnitude letter, only when a space follows it
    // ("12.4M plays", never the M of a name).
    let mut chars = rest.chars();
    if let (Some(magnitude), Some(next)) = (chars.next(), chars.next()) {
        if matches!(magnitude, 'k' | 'm' | 'b') && next.is_whitespace() {
            rest = rest[magnitude.len_utf8()..].trim_start();
        } else if !had_space {
            return false;
        }
    } else if !had_space {
        return false;
    }
    [
        "plays", "views", "likes", "songs", "tracks", "subscribers", "hours", "hour",
        "minutes", "minute", "seconds", "second",
    ]
    .iter()
    .any(|word| {
        rest.starts_with(word)
            && rest[word.len()..]
                .chars()
                .next()
                .map(|c| !c.is_alphanumeric() && c != '_')
                .unwrap_or(true)
    })
}

fn has_explicit_badge(node: Option<&Value>) -> Option<bool> {
    fn walk(node: &Value) -> bool {
        match node {
            Value::String(text) => text == "MUSIC_EXPLICIT_BADGE",
            Value::Array(items) => items.iter().any(walk),
            Value::Object(map) => map.values().any(walk),
            _ => false,
        }
    }
    node.filter(|n| walk(n)).map(|_| true)
}

fn find_string<'a>(node: &'a Value, key: &str) -> Option<&'a str> {
    match node {
        Value::Object(map) => {
            if let Some(Value::String(text)) = map.get(key) {
                return Some(text);
            }
            map.values().find_map(|v| find_string(v, key))
        }
        Value::Array(items) => items.iter().find_map(|v| find_string(v, key)),
        _ => None,
    }
}

fn has_key(node: &Value, key: &str) -> bool {
    match node {
        Value::Object(map) => map.contains_key(key) || map.values().any(|v| has_key(v, key)),
        Value::Array(items) => items.iter().any(|v| has_key(v, key)),
        _ => false,
    }
}

fn is_private_upload(renderer: &Value) -> bool {
    has_key(renderer, "musicDeletePrivatelyOwnedEntityCommand")
        || find_string(renderer, "musicVideoType")
            .map(|t| t.to_lowercase().contains("privately_owned"))
            .unwrap_or(false)
}

fn is_podcast_episode(renderer: &Value) -> bool {
    find_string(renderer, "musicVideoType") == Some("MUSIC_VIDEO_TYPE_PODCAST_EPISODE")
}

fn watch_music_video_type(watch_endpoint: Option<&Value>) -> Option<String> {
    s(
        o(
            o(watch_endpoint, "watchEndpointMusicSupportedConfigs"),
            "watchEndpointMusicConfig",
        ),
        "musicVideoType",
    )
}

fn music_video_type(renderer: &Value) -> Option<String> {
    watch_music_video_type(o(o(Some(renderer), "navigationEndpoint"), "watchEndpoint"))
        .or_else(|| {
            watch_music_video_type(o(
                o(
                    o(
                        o(o(Some(renderer), "overlay"), "musicItemThumbnailOverlayRenderer"),
                        "content",
                    ),
                    "musicPlayButtonRenderer",
                ),
                "playNavigationEndpoint",
            )
            .and_then(|e| e.get("watchEndpoint")))
        })
}

/// True for a video upload, false for a catalogue track, None unstated.
fn as_video(kind: Option<&str>) -> Option<bool> {
    match kind {
        Some("MUSIC_VIDEO_TYPE_ATV") => Some(false),
        Some("MUSIC_VIDEO_TYPE_OMV") | Some("MUSIC_VIDEO_TYPE_UGC") => Some(true),
        _ => None,
    }
}

fn extract_feedback_token(renderer: &Value) -> Option<String> {
    let items = a(o(o(Some(renderer), "menu"), "menuRenderer"), "items")?;
    for item in items {
        let Some(map) = item.as_object() else { continue };
        if map.keys().next().map(String::as_str) == Some("toggleMenuServiceItemRenderer") {
            continue;
        }
        let Some(service) = o(Some(item), "menuServiceItemRenderer") else {
            continue;
        };
        let icon = s(o(Some(service), "icon"), "iconType")
            .or_else(|| s(o(Some(service), "defaultIcon"), "iconType"));
        if icon.as_deref() != Some("DELETE") && icon.as_deref() != Some("REMOVE_FROM_HISTORY") {
            continue;
        }
        return find_feedback_token(service);
    }
    None
}

fn find_feedback_token(node: &Value) -> Option<String> {
    match node {
        Value::Object(map) => {
            if let Some(endpoint) = map.get("feedbackEndpoint").filter(|v| v.is_object()) {
                return s(Some(endpoint), "feedbackToken").filter(|t| !t.trim().is_empty());
            }
            map.values().find_map(find_feedback_token)
        }
        Value::Array(items) => items.iter().find_map(find_feedback_token),
        _ => None,
    }
}

// ---- Credits ----------------------------------------------------------------

#[derive(Debug, Clone, Default)]
struct Credits {
    artist_id: Option<String>,
    artist_name: Option<String>,
    artists: Vec<ArtistRef>,
    album_id: Option<String>,
    album_name: Option<String>,
}

/// The artist and album a run list links out to, and every credited
/// artist. Only the first ARTIST and ALBUM run become artist_id and
/// album_id; every ARTIST run is kept in artists, in order.
fn credits_of(runs: &[&Value]) -> Credits {
    let mut credits = Credits::default();
    for run in runs {
        let browse = o(o(Some(run), "navigationEndpoint"), "browseEndpoint");
        let Some(id) = s(browse, "browseId") else { continue };
        let kind = page_type(browse);
        if !kind.contains("ARTIST") && !kind.contains("ALBUM") {
            continue;
        }
        let name = s(Some(run), "text").unwrap_or_default();
        if kind.contains("ARTIST") {
            if !name.trim().is_empty() {
                credits.artists.push(ArtistRef {
                    id: Some(id.clone()),
                    name: name.clone(),
                });
            }
            if credits.artist_id.is_none() {
                credits.artist_id = Some(id);
                credits.artist_name = Some(name);
            }
        } else if credits.album_id.is_none() {
            credits.album_id = Some(id);
            credits.album_name = Some(name);
        }
    }
    credits
}

/// Every name in the artist segment, including names without a
/// browse link. Runs alternate name and separator inside a
/// bullet-delimited segment.
fn artist_names_from_runs(runs: &[&Value]) -> Option<String> {
    let mut groups: Vec<Vec<&Value>> = vec![Vec::new()];
    for run in runs {
        if s(Some(run), "text").map(|t| t.trim().to_string()).as_deref() == Some("•") {
            groups.push(Vec::new());
        } else if let Some(group) = groups.last_mut() {
            group.push(run);
        }
    }
    let group = groups.iter().find(|group| {
        group.iter().any(|run| {
            page_type(o(o(Some(run), "navigationEndpoint"), "browseEndpoint"))
                .contains("ARTIST")
        })
    })?;
    let mut names: Vec<String> = Vec::new();
    for (index, run) in group.iter().enumerate() {
        if index % 2 != 0 {
            continue;
        }
        if let Some(name) = s(Some(run), "text")
            .map(|t| t.trim().to_string())
            .filter(|t| !t.is_empty())
        {
            if !names.contains(&name) {
                names.push(name);
            }
        }
    }
    if names.is_empty() {
        None
    } else {
        Some(names.join(", "))
    }
}

/// The show an episode row's subtitle links to, by page type.
fn show_name_from_runs(runs: &[&Value]) -> Option<String> {
    runs.iter()
        .find(|run| {
            page_type(o(o(Some(run), "navigationEndpoint"), "browseEndpoint"))
                .contains("PODCAST_SHOW")
        })
        .and_then(|run| s(Some(run), "text"))
        .map(|t| t.trim().to_string())
        .filter(|t| !t.is_empty())
}

// ---- Rows -------------------------------------------------------------------

fn parse_browse_item(renderer: &Value) -> Option<SearchBrowse> {
    let endpoint = o(o(Some(renderer), "navigationEndpoint"), "browseEndpoint")?;
    let browse_id = s(Some(endpoint), "browseId")?;
    let kind = page_type(Some(endpoint));
    let title = runs_text(column_text(renderer, 0));
    if title.trim().is_empty() {
        return None;
    }
    let subtitle = runs_text(column_text(renderer, 1));
    // A playlist/album billed as a video chart would have every row
    // dropped anyway; skip the dead-end card.
    if contains_video_word(&title) || contains_video_word(&subtitle) {
        return None;
    }
    Some(SearchBrowse {
        browse_id,
        title,
        subtitle,
        thumbnail_url: best_thumbnail(renderer),
        browse_type: browse_type(&kind),
    })
}

fn subtitle_parts(subtitle: &str) -> Vec<String> {
    subtitle
        .split(" • ")
        .filter(|part| !part.trim().is_empty())
        .map(str::to_string)
        .collect()
}

fn row_type_of(parts: &[String]) -> Option<String> {
    parts
        .iter()
        .find(|part| TYPE_WORDS.contains(&part.to_lowercase().as_str()))
        .map(|part| part.to_lowercase())
}

fn artist_segment_of(parts: &[String]) -> Option<String> {
    parts
        .iter()
        .find(|part| {
            !is_duration(part)
                && !TYPE_WORDS.contains(&part.to_lowercase().as_str())
                && !is_tally(part)
        })
        .cloned()
}

fn parse_responsive_item(renderer: &Value, fallback: &Credits) -> Option<SearchSong> {
    let video_id = s(o(Some(renderer), "playlistItemData"), "videoId")
        .or_else(|| {
            s(
                o(
                    o(
                        o(
                            o(o(Some(renderer), "overlay"), "musicItemThumbnailOverlayRenderer"),
                            "content",
                        ),
                        "musicPlayButtonRenderer",
                    ),
                    "playNavigationEndpoint",
                )
                .and_then(|e| e.get("watchEndpoint")),
                "videoId",
            )
        })?;
    let title = runs_text(column_text(renderer, 0));
    if title.trim().is_empty() {
        return None;
    }
    let subtitle_runs = runs_of(column_text(renderer, 1));
    let subtitle: String = subtitle_runs
        .iter()
        .filter_map(|run| s(Some(run), "text"))
        .collect();
    let parts = subtitle_parts(&subtitle);
    let duration = parts
        .last()
        .filter(|part| is_duration(part))
        .cloned()
        .or_else(|| {
            a(Some(renderer), "fixedColumns").and_then(|columns| {
                columns.iter().find_map(|column| {
                    let text = runs_text(o(
                        o(Some(column), "musicResponsiveListItemFixedColumnRenderer"),
                        "text",
                    ));
                    if is_duration(&text) {
                        Some(text)
                    } else {
                        None
                    }
                })
            })
        });
    let row_type = row_type_of(&parts);
    let artist_segment = artist_segment_of(&parts);
    let credits = credits_of(&all_column_runs(renderer));
    let credited_artists = artist_names_from_runs(&subtitle_runs);
    let show = show_name_from_runs(&subtitle_runs);
    let episode = row_type.as_deref() == Some("episode") || show.is_some();
    let video_type = if is_podcast_episode(renderer) && !episode {
        Some(true)
    } else {
        as_video(music_video_type(renderer).as_deref())
    };
    let artist = credited_artists
        .or_else(|| credits.artist_name.clone().filter(|n| !n.trim().is_empty()))
        .or_else(|| show.clone())
        .or_else(|| artist_segment.clone())
        .or_else(|| fallback.artist_name.clone())
        .unwrap_or_else(|| "Unknown artist".to_string());
    Some(SearchSong {
        video_id,
        title,
        artist,
        artist_segment,
        thumbnail_url: best_thumbnail(renderer),
        duration_text: duration,
        artist_id: credits.artist_id.clone().or_else(|| fallback.artist_id.clone()),
        artists: if credits.artists.is_empty() {
            fallback.artists.clone()
        } else {
            credits.artists.clone()
        },
        album_id: credits.album_id.clone().or_else(|| fallback.album_id.clone()),
        album_name: credits
            .album_name
            .clone()
            .or_else(|| fallback.album_name.clone()),
        is_video: !episode
            && (row_type.as_deref() == Some("video")
                || video_type.unwrap_or_else(|| thumbnail_not_square(renderer))),
        is_podcast: episode,
        is_explicit: has_explicit_badge(Some(renderer)),
        set_video_id: s(o(Some(renderer), "playlistItemData"), "playlistSetVideoId"),
        feedback_token: extract_feedback_token(renderer),
        private_upload: is_private_upload(renderer),
    })
}

fn parse_card_song(renderer: &Value) -> Option<SearchSong> {
    let watch = o(o(Some(renderer), "onTap"), "watchEndpoint");
    let video_id = s(watch, "videoId")?;
    let title = runs_text(renderer.get("title"));
    if title.trim().is_empty() {
        return None;
    }
    let subtitle_runs = runs_of(renderer.get("subtitle"));
    let subtitle: String = subtitle_runs
        .iter()
        .filter_map(|run| s(Some(run), "text"))
        .collect();
    let parts = subtitle_parts(&subtitle);
    let duration = parts.last().filter(|part| is_duration(part)).cloned();
    let row_type = row_type_of(&parts);
    let credits = credits_of(&subtitle_runs);
    let credited_artists = artist_names_from_runs(&subtitle_runs);
    let artist_segment = artist_segment_of(&parts);
    let video_type = as_video(watch_music_video_type(watch).as_deref());
    let artist = credited_artists
        .or_else(|| credits.artist_name.clone().filter(|n| !n.trim().is_empty()))
        .or_else(|| artist_segment.clone())
        .unwrap_or_else(|| "Unknown artist".to_string());
    Some(SearchSong {
        video_id,
        title,
        artist,
        artist_segment,
        thumbnail_url: best_thumbnail(renderer),
        duration_text: duration,
        artist_id: credits.artist_id.clone(),
        artists: credits.artists.clone(),
        album_id: credits.album_id.clone(),
        album_name: credits.album_name.clone(),
        is_video: row_type.as_deref() == Some("video")
            || video_type.unwrap_or_else(|| thumbnail_not_square(renderer)),
        is_podcast: false,
        is_explicit: has_explicit_badge(renderer.get("subtitleBadges")),
        set_video_id: None,
        feedback_token: None,
        private_upload: is_private_upload(renderer),
    })
}

/// Who the rows inside a promoted card are by — only artist cards,
/// which is why this reads onTap rather than the subtitle.
fn card_shelf_credit(card: &Value) -> Option<Credits> {
    let endpoint = o(o(Some(card), "onTap"), "browseEndpoint")?;
    if !page_type(Some(endpoint)).contains("ARTIST") {
        return None;
    }
    let name = runs_text(card.get("title"));
    if name.trim().is_empty() {
        return None;
    }
    Some(Credits {
        artist_id: s(Some(endpoint), "browseId"),
        artist_name: Some(name),
        ..Credits::default()
    })
}

fn parse_card_browse(renderer: &Value) -> Option<SearchBrowse> {
    let endpoint = o(o(Some(renderer), "onTap"), "browseEndpoint")?;
    let browse_id = s(Some(endpoint), "browseId")?;
    let kind = page_type(Some(endpoint));
    // An unmatched upload billed as an episode does not get the top slot.
    if kind.contains("NON_MUSIC_AUDIO_TRACK") {
        return None;
    }
    let title = runs_text(renderer.get("title"));
    if title.trim().is_empty() {
        return None;
    }
    let subtitle = runs_text(renderer.get("subtitle"));
    if contains_video_word(&title) || contains_video_word(&subtitle) {
        return None;
    }
    Some(SearchBrowse {
        browse_id,
        title,
        subtitle,
        thumbnail_url: best_thumbnail(renderer),
        browse_type: browse_type(&kind),
    })
}

/// Only the first continuation renderer's endpoint is read, at
/// exactly those two depths; a token found deeper may page a
/// different shelf than the one asked for.
fn continuation_token(root: &Value) -> Option<String> {
    let endpoint = collect_renderers(root, "continuationItemRenderer")
        .first()
        .and_then(|r| o(Some(r), "continuationEndpoint"));
    let command = o(endpoint, "continuationCommand").or_else(|| {
        a(o(endpoint, "commandExecutorCommand"), "commands").and_then(|commands| {
            commands
                .iter()
                .find_map(|c| o(Some(c), "continuationCommand"))
        })
    });
    if let Some(token) = s(command, "token") {
        return Some(token);
    }
    collect_renderers(root, "nextContinuationData")
        .first()
        .and_then(|r| s(Some(r), "continuation"))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn row(video: &str, title: &str, subtitle_runs: Value) -> Value {
        json!({"musicResponsiveListItemRenderer": {
            "playlistItemData": {"videoId": video},
            "flexColumns": [
                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": title}]}}},
                {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": subtitle_runs}}}
            ],
            "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [
                {"url": "https://img.example/sq.jpg", "width": 120, "height": 120}
            ]}}}
        }})
    }

    #[test]
    fn search_page_rows_browse_first_dedupe_and_continuation() {
        let artist_run = json!({"text": "The Examples", "navigationEndpoint": {"browseEndpoint": {
            "browseId": "UCexample",
            "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}}
        }}});
        let response = json!({"contents": [
            row("vid1", "Midnight Run", json!([{"text": "Song"}, {"text": " • "}, artist_run, {"text": " • "}, {"text": "3:45"}])),
            row("vid1", "Midnight Run again", json!([{"text": "Song"}])),
            {"musicResponsiveListItemRenderer": {
                "navigationEndpoint": {"browseEndpoint": {
                    "browseId": "MPREb_album",
                    "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}}
                }},
                "overlay": {"musicItemThumbnailOverlayRenderer": {"content": {"musicPlayButtonRenderer": {
                    "playNavigationEndpoint": {"watchEndpoint": {"videoId": "playalbumvid"}}
                }}}},
                "flexColumns": [
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Night Drive"}]}}},
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Album • 2024"}]}}}
                ]
            }},
            {"continuationItemRenderer": {"continuationEndpoint": {"continuationCommand": {"token": "TOK"}}}}
        ]});
        let page = parse_search_page(&response, false);
        assert_eq!(page.rows.len(), 2);
        match &page.rows[0] {
            SearchRow::Track(song) => {
                assert_eq!(song.video_id, "vid1");
                assert_eq!(song.artist, "The Examples");
                assert_eq!(song.artist_id.as_deref(), Some("UCexample"));
                assert_eq!(song.duration_text.as_deref(), Some("3:45"));
                assert!(!song.is_video);
            }
            other => panic!("expected track, got {other:?}"),
        }
        match &page.rows[1] {
            SearchRow::Browse(item) => {
                assert_eq!(item.browse_id, "MPREb_album");
                assert_eq!(item.browse_type, "ALBUM");
            }
            other => panic!("expected browse, got {other:?}"),
        }
        assert_eq!(page.continuation.as_deref(), Some("TOK"));
    }

    #[test]
    fn videos_only_on_videos_tab_and_top_card_leads() {
        let response = json!({"contents": [
            {"musicCardShelfRenderer": {
                "onTap": {"watchEndpoint": {"videoId": "topvid"}},
                "title": {"runs": [{"text": "Top Song"}]},
                "subtitle": {"runs": [{"text": "Song • The Examples • 3:00"}]},
                "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [
                    {"url": "https://img.example/sq.jpg", "width": 120, "height": 120}
                ]}}}
            }},
            row("vidmv", "A Video", json!([{"text": "Video"}, {"text": " • "}, {"text": "The Examples"}, {"text": " • "}, {"text": "4:00"}])),
            row("vidsong", "A Song", json!([{"text": "Song"}, {"text": " • "}, {"text": "The Examples"}, {"text": " • "}, {"text": "4:00"}]))
        ]});
        let all = parse_search_page(&response, false);
        assert_eq!(all.rows.len(), 2);
        assert!(matches!(all.rows[0], SearchRow::TopTrack(_)));
        assert!(matches!(&all.rows[1], SearchRow::Track(s) if s.video_id == "vidsong"));
        let videos = parse_search_page(&response, true);
        assert_eq!(videos.rows.len(), 1);
        assert!(matches!(&videos.rows[0], SearchRow::Track(s) if s.video_id == "vidmv" && s.is_video));
    }

    #[test]
    fn artist_card_credit_flows_to_its_rows() {
        let response = json!({"contents": [
            {"musicCardShelfRenderer": {
                "onTap": {"browseEndpoint": {
                    "browseId": "UCmcstan",
                    "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ARTIST"}}
                }},
                "title": {"runs": [{"text": "MC Example"}]},
                "subtitle": {"runs": [{"text": "Artist"}]},
                "contents": [
                    row("cardrow", "Card Song", json!([{"text": "Song"}, {"text": " • "}, {"text": "3:16"}]))
                ]
            }}
        ]});
        let page = parse_search_page(&response, false);
        let track = page.rows.iter().find_map(|r| match r {
            SearchRow::Track(song) => Some(song),
            _ => None,
        });
        let track = track.expect("card row parsed");
        assert_eq!(track.artist, "MC Example");
        assert_eq!(track.artist_id.as_deref(), Some("UCmcstan"));
    }

    #[test]
    fn tally_and_video_word() {
        assert!(is_tally("12.4M plays"));
        assert!(is_tally("13 songs"));
        assert!(!is_tally("21 Savage"));
        assert!(!is_tally("50 Cent"));
        assert!(contains_video_word("Daily Top Music Videos"));
        assert!(contains_video_word("50 videos"));
        assert!(!contains_video_word("Videotape"));
        assert!(is_duration("3:45"));
        assert!(!is_duration("1:02:03"));
    }

    #[test]
    fn junk_is_empty_not_panic() {
        assert!(parse_search_page(&json!({}), false).rows.is_empty());
        assert!(parse_search_page(&json!([]), true).rows.is_empty());
        assert!(parse_search_page(&json!({"musicResponsiveListItemRenderer": {}}), false)
            .rows
            .is_empty());
    }
}
