//! Parser for InnerTube-style search responses.
//!
//! Written from the public shape of the format: renderer objects with
//! `runs` of styled text, `navigationEndpoint`s carrying a `videoId`
//! (track) or `browseId` (album/artist/playlist), thumbnails under
//! `musicThumbnailRenderer`, and continuation tokens. The parser walks
//! the JSON tree and collects every list-item renderer it finds, so
//! shelf/tab layout changes do not break it. Test fixtures are
//! hand-written for this project.

use crate::model::*;
use serde_json::Value;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum ParseError {
    InvalidJson(String),
}

pub fn parse_search_json(input: &str) -> Result<SearchResults, ParseError> {
    let value: Value =
        serde_json::from_str(input).map_err(|e| ParseError::InvalidJson(e.to_string()))?;
    Ok(parse_search_response(&value))
}

pub fn parse_search_response(root: &Value) -> SearchResults {
    let mut out = SearchResults::default();
    walk(root, &mut out);
    out
}

fn walk(value: &Value, out: &mut SearchResults) {
    match value {
        Value::Object(map) => {
            if let Some(item) = map.get("musicResponsiveListItemRenderer") {
                classify_item(item, out);
                return;
            }
            if out.continuation.is_none() {
                if let Some(token) = continuation_token(map) {
                    out.continuation = Some(token);
                }
            }
            for v in map.values() {
                walk(v, out);
            }
        }
        Value::Array(items) => {
            for v in items {
                walk(v, out);
            }
        }
        _ => {}
    }
}

fn continuation_token(map: &serde_json::Map<String, Value>) -> Option<String> {
    map.get("continuationCommand")?
        .get("token")?
        .as_str()
        .map(str::to_string)
}

#[derive(Default)]
struct Run {
    text: String,
    video_id: Option<String>,
    browse_id: Option<String>,
}

fn runs_of(text_obj: &Value) -> Vec<Run> {
    let mut runs = Vec::new();
    if let Some(arr) = text_obj.get("runs").and_then(Value::as_array) {
        for r in arr {
            let endpoint = r.get("navigationEndpoint");
            runs.push(Run {
                text: r
                    .get("text")
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .to_string(),
                video_id: endpoint
                    .and_then(|e| e.get("watchEndpoint"))
                    .and_then(|w| w.get("videoId"))
                    .and_then(Value::as_str)
                    .map(str::to_string),
                browse_id: endpoint
                    .and_then(|e| e.get("browseEndpoint"))
                    .and_then(|b| b.get("browseId"))
                    .and_then(Value::as_str)
                    .map(str::to_string),
            });
        }
    } else if let Some(s) = text_obj.get("simpleText").and_then(Value::as_str) {
        runs.push(Run {
            text: s.to_string(),
            ..Default::default()
        });
    }
    runs
}

fn flex_columns(item: &Value) -> Vec<Vec<Run>> {
    let mut cols = Vec::new();
    if let Some(arr) = item.get("flexColumns").and_then(Value::as_array) {
        for col in arr {
            if let Some(text) = col
                .get("musicResponsiveListItemFlexColumnRenderer")
                .and_then(|r| r.get("text"))
            {
                cols.push(runs_of(text));
            }
        }
    }
    cols
}

fn thumbnail_url(item: &Value) -> Option<String> {
    let thumbs = item
        .get("thumbnail")?
        .get("musicThumbnailRenderer")?
        .get("thumbnail")?
        .get("thumbnails")?
        .as_array()?;
    // Largest by width, else last.
    thumbs
        .iter()
        .max_by_key(|t| t.get("width").and_then(Value::as_u64).unwrap_or(0))
        .and_then(|t| t.get("url"))
        .and_then(Value::as_str)
        .map(str::to_string)
}

fn is_explicit(item: &Value) -> bool {
    fn contains_explicit(v: &Value) -> bool {
        match v {
            Value::Object(map) => {
                map.get("iconType").and_then(Value::as_str) == Some("MUSIC_EXPLICIT_BADGE")
                    || map.values().any(contains_explicit)
            }
            Value::Array(items) => items.iter().any(contains_explicit),
            _ => false,
        }
    }
    item.get("badges").map(contains_explicit).unwrap_or(false)
}

fn classify_item(item: &Value, out: &mut SearchResults) {
    let cols = flex_columns(item);
    if cols.is_empty() || cols[0].is_empty() {
        return;
    }
    let title = cols[0]
        .iter()
        .map(|r| r.text.as_str())
        .collect::<String>()
        .trim()
        .to_string();
    if title.is_empty() {
        return;
    }
    let title_video = cols[0].iter().find_map(|r| r.video_id.clone());
    let title_browse = cols[0].iter().find_map(|r| r.browse_id.clone());
    let playlist_video = item
        .get("playlistItemData")
        .and_then(|d| d.get("videoId"))
        .and_then(Value::as_str)
        .map(str::to_string);
    let detail: Vec<&Run> = cols.iter().skip(1).flatten().collect();
    let thumb = thumbnail_url(item);
    let explicit = is_explicit(item);

    if let Some(video_id) = title_video.or(playlist_video) {
        let mut artists = Vec::new();
        let mut album = None;
        let mut duration_ms = None;
        for run in &detail {
            if let Some(d) = parse_duration_ms(run.text.trim()) {
                duration_ms = Some(d);
            } else if let Some(browse) = &run.browse_id {
                if browse.starts_with("MPRE") {
                    album = Some(AlbumRef {
                        id: Some(browse.clone()),
                        title: run.text.trim().to_string(),
                    });
                } else if !run.text.trim().is_empty() {
                    artists.push(ArtistRef {
                        id: Some(browse.clone()),
                        name: run.text.trim().to_string(),
                    });
                }
            }
        }
        out.tracks.push(Track {
            id: video_id,
            title,
            artists,
            album,
            duration_ms,
            thumbnail_url: thumb,
            explicit,
        });
        return;
    }

    let Some(browse_id) = title_browse else {
        return;
    };
    let detail_text: Vec<String> = detail.iter().map(|r| r.text.trim().to_string()).collect();
    if browse_id.starts_with("MPRE") {
        let year = detail_text
            .iter()
            .find_map(|t| t.parse::<u32>().ok().filter(|y| (1900..=2100).contains(y)));
        let artists = detail
            .iter()
            .filter(|r| r.browse_id.is_some() && !r.text.trim().is_empty())
            .map(|r| ArtistRef {
                id: r.browse_id.clone(),
                name: r.text.trim().to_string(),
            })
            .collect();
        out.albums.push(Album {
            id: browse_id,
            title,
            artists,
            year,
            thumbnail_url: thumb,
            explicit,
        });
    } else if browse_id.starts_with("UC") {
        out.artists.push(Artist {
            id: browse_id,
            name: title,
            thumbnail_url: thumb,
            subscribers: detail_text
                .iter()
                .find(|t| t.contains("subscriber") || t.contains("monthly"))
                .cloned(),
        });
    } else if browse_id.starts_with("VL") || browse_id.starts_with("PL") {
        let track_count = detail_text.iter().find_map(|t| {
            t.split_whitespace()
                .next()
                .and_then(|n| n.replace(',', "").parse::<u32>().ok())
                .filter(|_| t.contains("song"))
        });
        out.playlists.push(Playlist {
            id: browse_id,
            title,
            description: None,
            track_count,
            thumbnail_url: thumb,
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // Hand-written fixture in the public InnerTube shape.
    const FIXTURE: &str = r#"{
      "contents": {"sectionListRenderer": {"contents": [
        {"musicShelfRenderer": {"contents": [
          {"musicResponsiveListItemRenderer": {
            "playlistItemData": {"videoId": "vid001"},
            "flexColumns": [
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Midnight Run", "navigationEndpoint": {"watchEndpoint": {"videoId": "vid001"}}}
              ]}}},
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Song"}, {"text": " • "},
                {"text": "The Examples", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCexampleartist"}}},
                {"text": " • "},
                {"text": "Night Drive", "navigationEndpoint": {"browseEndpoint": {"browseId": "MPREb_examplealbum"}}},
                {"text": " • "}, {"text": "3:45"}
              ]}}}
            ],
            "thumbnail": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [
              {"url": "https://img.example/small.jpg", "width": 60},
              {"url": "https://img.example/big.jpg", "width": 544}
            ]}}},
            "badges": [{"musicInlineBadgeRenderer": {"icon": {"iconType": "MUSIC_EXPLICIT_BADGE"}}}]
          }},
          {"musicResponsiveListItemRenderer": {
            "flexColumns": [
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Night Drive", "navigationEndpoint": {"browseEndpoint": {"browseId": "MPREb_examplealbum"}}}
              ]}}},
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Album"}, {"text": " • "},
                {"text": "The Examples", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCexampleartist"}}},
                {"text": " • "}, {"text": "2024"}
              ]}}}
            ]
          }},
          {"musicResponsiveListItemRenderer": {
            "flexColumns": [
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "The Examples", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCexampleartist"}}}
              ]}}},
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Artist"}, {"text": " • "}, {"text": "1.2M monthly audience"}
              ]}}}
            ]
          }},
          {"musicResponsiveListItemRenderer": {
            "flexColumns": [
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Chill Mix", "navigationEndpoint": {"browseEndpoint": {"browseId": "VLPLexamplelist"}}}
              ]}}},
              {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [
                {"text": "Playlist"}, {"text": " • "}, {"text": "42 songs"}
              ]}}}
            ]
          }}
        ]}},
        {"continuationItemRenderer": {"continuationEndpoint": {
          "continuationCommand": {"token": "CONT_TOKEN_123"}
        }}}
      ]}}
    }"#;

    #[test]
    fn parses_all_kinds() {
        let r = parse_search_json(FIXTURE).unwrap();
        assert_eq!(r.tracks.len(), 1);
        let t = &r.tracks[0];
        assert_eq!(t.id, "vid001");
        assert_eq!(t.title, "Midnight Run");
        assert_eq!(t.artist_line(), "The Examples");
        assert_eq!(t.album.as_ref().unwrap().title, "Night Drive");
        assert_eq!(t.duration_ms, Some(225_000));
        assert_eq!(
            t.thumbnail_url.as_deref(),
            Some("https://img.example/big.jpg")
        );
        assert!(t.explicit);
        assert_eq!(r.albums.len(), 1);
        assert_eq!(r.albums[0].year, Some(2024));
        assert_eq!(r.artists.len(), 1);
        assert_eq!(r.playlists.len(), 1);
        assert_eq!(r.playlists[0].track_count, Some(42));
        assert_eq!(r.continuation.as_deref(), Some("CONT_TOKEN_123"));
    }

    #[test]
    fn junk_is_empty_not_panic() {
        assert!(parse_search_json("{}").unwrap().is_empty());
        assert!(parse_search_json("[]").unwrap().is_empty());
        assert!(parse_search_json("not json").is_err());
        let r = parse_search_json(r#"{"musicResponsiveListItemRenderer": {"flexColumns": []}}"#)
            .unwrap();
        assert!(r.is_empty());
    }
}
