//! LRC lyrics parsing and lookup.
//!
//! Supports the public LRC format: `[mm:ss.xx]` line timestamps
//! (several per line), metadata tags (`[ti:]`, `[ar:]`, `[offset:]`,
//! ...), and enhanced word timestamps `<mm:ss.xx>` inside a line.

use std::collections::BTreeMap;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Word {
    pub time_ms: i64,
    pub text: String,
    /// The segment exactly as written, spacing included. Whether a run
    /// ends in whitespace is the only thing saying where one word stops
    /// and a syllable of the next begins, so the shell needs it raw.
    /// A closing stamp with no segment after it comes back as a word
    /// with empty text/raw: it states where the previous word stopped.
    pub raw: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LyricLine {
    pub time_ms: i64,
    pub text: String,
    pub words: Vec<Word>,
    /// Enhanced-LRC duet voice (`v1:`, `v2:` after the stamp), lowercased.
    pub singer: Option<String>,
    /// The `<R>` alignment marker this app's own writer emits for a line
    /// sung from the right-hand side of the panel.
    pub alignment_end: bool,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Lyrics {
    pub metadata: BTreeMap<String, String>,
    pub offset_ms: i64,
    pub lines: Vec<LyricLine>,
}

/// Parse `mm:ss`, `mm:ss.x`, `mm:ss.xx`, `mm:ss.xxx` or `hh:mm:ss.xx`
/// into milliseconds. Returns `None` for anything else.
fn parse_timestamp(s: &str) -> Option<i64> {
    let (main, frac_ms) = match s.split_once('.') {
        Some((main, frac)) => {
            if frac.is_empty() || frac.len() > 3 || !frac.bytes().all(|b| b.is_ascii_digit()) {
                return None;
            }
            let scale = [100, 10, 1][frac.len() - 1];
            (main, frac.parse::<i64>().ok()? * scale)
        }
        None => (s, 0),
    };
    if frac_ms == 0 && !s.contains('.') {
        // `mm:ss:ff` — the colon-fraction form some A2 writers emit.
        let parts: Vec<&str> = s.split(':').collect();
        if parts.len() == 3 && (2..=3).contains(&parts[2].len()) {
            if let (Ok(m), Ok(sec), Ok(frac)) = (
                parts[0].parse::<i64>(),
                parts[1].parse::<i64>(),
                parts[2].parse::<i64>(),
            ) {
                if sec < 60 && parts.iter().all(|p| p.bytes().all(|b| b.is_ascii_digit())) {
                    let scale = if parts[2].len() == 3 { 1 } else { 10 };
                    return Some((m * 60 + sec) * 1000 + frac * scale);
                }
            }
        }
    }
    let parts: Vec<&str> = main.split(':').collect();
    let nums: Option<Vec<i64>> = parts
        .iter()
        .map(|p| {
            if p.is_empty() || !p.bytes().all(|b| b.is_ascii_digit()) {
                None
            } else {
                p.parse().ok()
            }
        })
        .collect();
    match nums?.as_slice() {
        [m, sec] if *sec < 60 => Some((m * 60 + sec) * 1000 + frac_ms),
        [h, m, sec] if *m < 60 && *sec < 60 => Some(((h * 60 + m) * 60 + sec) * 1000 + frac_ms),
        _ => None,
    }
}

/// Split leading `[...]` tags off a line; returns (tags, rest).
fn leading_tags(line: &str) -> (Vec<&str>, &str) {
    let mut tags = Vec::new();
    let mut rest = line.trim_start();
    while let Some(stripped) = rest.strip_prefix('[') {
        match stripped.find(']') {
            Some(end) => {
                tags.push(&stripped[..end]);
                rest = stripped[end + 1..].trim_start();
            }
            None => break,
        }
    }
    (tags, rest)
}

/// Extract enhanced-LRC word segments `<mm:ss.xx>text` from a line.
/// Returns (plain text, words). Word times are raw (pre-offset).
fn parse_words(text: &str) -> (String, Vec<Word>) {
    if !text.contains('<') {
        return (text.trim().to_string(), Vec::new());
    }
    let mut plain = String::new();
    let mut words = Vec::new();
    let mut rest = text;
    loop {
        let Some(pos) = rest.find('<') else {
            plain.push_str(rest);
            break;
        };
        // A `<` that does not open a word stamp is sung text, not markup.
        let stamp = rest[pos + 1..]
            .find('>')
            .and_then(|end| parse_timestamp(&rest[pos + 1..pos + 1 + end]).map(|t| (t, end)));
        let Some((time_ms, end)) = stamp else {
            plain.push_str(&rest[..pos + 1]);
            rest = &rest[pos + 1..];
            continue;
        };
        plain.push_str(&rest[..pos]);
        let after = &rest[pos + 1 + end + 1..];
        // The segment runs until the next word stamp; a bare `<` inside
        // it is text and stays in the segment.
        let mut seg_end = after.len();
        let mut scan = 0;
        while let Some(rel) = after[scan..].find('<') {
            let at = scan + rel;
            let is_stamp = after[at + 1..]
                .find('>')
                .map(|e| parse_timestamp(&after[at + 1..at + 1 + e]).is_some())
                .unwrap_or(false);
            if is_stamp {
                seg_end = at;
                break;
            }
            scan = at + 1;
        }
        let segment = &after[..seg_end];
        plain.push_str(segment);
        // Every stamp becomes a word, even a closing stamp with no
        // segment: that terminator is what gives the last sung word
        // its end, and dropping it here would lose that.
        words.push(Word {
            time_ms,
            text: segment.trim().to_string(),
            raw: segment.to_string(),
        });
        rest = &after[seg_end..];
        if rest.is_empty() {
            break;
        }
    }
    (plain.trim().to_string(), words)
}

/// Split an enhanced-LRC duet voice tag (`v1:`, `v2:`) off the front of
/// a line body. The tag names the singer; it is not part of the words.
fn split_voice_tag(rest: &str) -> (Option<String>, &str) {
    let trimmed = rest.trim_start();
    let bytes = trimmed.as_bytes();
    if bytes.len() >= 3 && (bytes[0] == b'v' || bytes[0] == b'V') {
        let mut i = 1;
        while i < bytes.len() && bytes[i].is_ascii_digit() {
            i += 1;
        }
        if i > 1 && i < bytes.len() && bytes[i] == b':' {
            let singer = trimmed[..i].to_lowercase();
            return (Some(singer), trimmed[i + 1..].trim_start());
        }
    }
    (None, rest)
}

impl Lyrics {
    pub fn parse(input: &str) -> Lyrics {
        let mut lyrics = Lyrics::default();
        // (raw_time, text, raw_words) before offset is applied, since
        // the offset tag may appear after timed lines.
        let mut raw: Vec<(i64, String, Vec<Word>, Option<String>, bool)> = Vec::new();
        for line in input.lines() {
            let (tags, rest) = leading_tags(line);
            let mut times = Vec::new();
            for tag in tags {
                if let Some(t) = parse_timestamp(tag) {
                    times.push(t);
                } else if let Some((key, value)) = tag.split_once(':') {
                    let key = key.trim().to_lowercase();
                    let value = value.trim().to_string();
                    if key == "offset" {
                        lyrics.offset_ms = value.parse().unwrap_or(0);
                    }
                    lyrics.metadata.insert(key, value);
                }
            }
            if times.is_empty() {
                continue;
            }
            // `<R>` alignment marker first, then the duet voice tag —
            // the order this app's own writer emits them in.
            let (alignment_end, rest) = match rest.strip_prefix("<R>") {
                Some(stripped) => (true, stripped),
                None => (false, rest),
            };
            let (singer, rest) = split_voice_tag(rest);
            let (text, words) = parse_words(rest);
            let first = times[0];
            for t in times {
                let shift = t - first;
                let shifted = words
                    .iter()
                    .map(|w| Word {
                        time_ms: w.time_ms + shift,
                        text: w.text.clone(),
                        raw: w.raw.clone(),
                    })
                    .collect();
                raw.push((t, text.clone(), shifted, singer.clone(), alignment_end));
            }
        }
        // Positive offset = lyrics appear sooner, so subtract it.
        lyrics.lines = raw
            .into_iter()
            .map(|(t, text, words, singer, alignment_end)| LyricLine {
                time_ms: t - lyrics.offset_ms,
                text,
                words: words
                    .into_iter()
                    .map(|w| Word {
                        time_ms: w.time_ms - lyrics.offset_ms,
                        text: w.text,
                        raw: w.raw,
                    })
                    .collect(),
                singer,
                alignment_end,
            })
            .collect();
        lyrics.lines.sort_by_key(|l| l.time_ms);
        lyrics
    }

    pub fn title(&self) -> Option<&str> {
        self.metadata.get("ti").map(String::as_str)
    }

    pub fn artist(&self) -> Option<&str> {
        self.metadata.get("ar").map(String::as_str)
    }

    /// Index of the line active at `time_ms` (last line at or before
    /// it), via binary search. `None` before the first line.
    pub fn active_line(&self, time_ms: i64) -> Option<usize> {
        let idx = self.lines.partition_point(|l| l.time_ms <= time_ms);
        idx.checked_sub(1)
    }

    /// Index of the active word within a line, if it has word timing.
    pub fn active_word(&self, line: usize, time_ms: i64) -> Option<usize> {
        let words = &self.lines.get(line)?.words;
        let idx = words.partition_point(|w| w.time_ms <= time_ms);
        idx.checked_sub(1)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE: &str = "\
[ti:Test Song]
[ar:Test Artist]
[offset:+500]
[00:10.00]First line
[00:05.50][00:20.00]Repeated line
[00:15.25]Third line
plain untimed text
[00:25.00]<00:25.00>Hello <00:25.50>brave <00:26.00>world
";

    #[test]
    fn parses_metadata_offset_and_multi_timestamp() {
        let l = Lyrics::parse(SAMPLE);
        assert_eq!(l.title(), Some("Test Song"));
        assert_eq!(l.artist(), Some("Test Artist"));
        assert_eq!(l.offset_ms, 500);
        assert_eq!(l.lines.len(), 5);
        // Sorted, offset subtracted (positive = sooner).
        assert_eq!(l.lines[0].time_ms, 5_000);
        assert_eq!(l.lines[0].text, "Repeated line");
        assert_eq!(l.lines[1].time_ms, 9_500);
        assert_eq!(l.lines[3].time_ms, 19_500);
        assert_eq!(l.lines[3].text, "Repeated line");
    }

    #[test]
    fn word_timing() {
        let l = Lyrics::parse(SAMPLE);
        let line = &l.lines[4];
        assert_eq!(line.text, "Hello brave world");
        assert_eq!(line.words.len(), 3);
        assert_eq!(line.words[1].text, "brave");
        assert_eq!(line.words[1].time_ms, 25_000);
        assert_eq!(l.active_word(4, 25_100), Some(1));
        assert_eq!(l.active_word(4, 24_000), None);
    }

    #[test]
    fn voice_alignment_raw_words_and_terminator() {
        let l = Lyrics::parse(
            "[00:01.00]v1: Hello there\n\
             [00:03.00]<R>v2: <00:03.00>e<00:03.20>nough <00:03.60>now<00:04.00>\n\
             [00:05:50]colon fraction",
        );
        assert_eq!(l.lines.len(), 3);
        assert_eq!(l.lines[0].singer.as_deref(), Some("v1"));
        assert_eq!(l.lines[0].text, "Hello there");
        assert!(!l.lines[0].alignment_end);
        assert_eq!(l.lines[1].singer.as_deref(), Some("v2"));
        assert!(l.lines[1].alignment_end);
        assert_eq!(l.lines[1].text, "enough now");
        // Raw segments keep their spacing; the closing stamp survives
        // as an empty terminator word.
        let raws: Vec<&str> = l.lines[1].words.iter().map(|w| w.raw.as_str()).collect();
        assert_eq!(raws, vec!["e", "nough ", "now", ""]);
        assert_eq!(l.lines[1].words[3].time_ms, 4_000);
        assert_eq!(l.lines[2].time_ms, 5_500);
    }

    #[test]
    fn active_line_lookup() {
        let l = Lyrics::parse(SAMPLE);
        assert_eq!(l.active_line(0), None);
        assert_eq!(l.active_line(5_000), Some(0));
        assert_eq!(l.active_line(9_499), Some(0));
        assert_eq!(l.active_line(9_500), Some(1));
        assert_eq!(l.active_line(999_999), Some(4));
    }

    #[test]
    fn timestamp_formats_and_junk() {
        let l = Lyrics::parse("[00:01]a\n[00:02.5]b\n[01:02:03.456]c\n[xx]d\n[]e\n");
        assert_eq!(l.lines.len(), 3);
        assert_eq!(l.lines[0].time_ms, 1_000);
        assert_eq!(l.lines[1].time_ms, 2_500);
        assert_eq!(l.lines[2].time_ms, 3_723_456);
        assert!(Lyrics::parse("").lines.is_empty());
        assert!(Lyrics::parse("no tags at all").lines.is_empty());
    }
}
