//! Text normalization and matching for artist/title comparison.
//!
//! Normalization folds case, accents and spacing only. Letters from
//! scripts such as Cyrillic, Greek, Devanagari and CJK must survive:
//! only combining marks in the U+0300..=U+036F block are dropped after
//! NFD decomposition, never whole scripts.

use unicode_normalization::UnicodeNormalization;

/// Fold a name/title into a comparable form: NFD, drop combining
/// diacritical marks (U+0300..=U+036F), expand a few Latin letters that
/// do not decompose, lowercase, collapse whitespace.
pub fn normalize(input: &str) -> String {
    let mut folded = String::with_capacity(input.len());
    for ch in input.nfd() {
        if ('\u{0300}'..='\u{036f}').contains(&ch) {
            continue;
        }
        match ch {
            'ß' | 'ẞ' => folded.push_str("ss"),
            'æ' | 'Æ' => folded.push_str("ae"),
            'œ' | 'Œ' => folded.push_str("oe"),
            'ø' | 'Ø' => folded.push('o'),
            'đ' | 'Đ' | 'ð' | 'Ð' => folded.push('d'),
            'ł' | 'Ł' => folded.push('l'),
            'þ' | 'Þ' => folded.push_str("th"),
            'ı' => folded.push('i'),
            _ => folded.push(ch),
        }
    }
    folded
        .to_lowercase()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
}

/// True when both sides normalize to the same non-empty string.
pub fn is_exact_match(answer: &str, wanted: &str) -> bool {
    let wanted = normalize(wanted);
    !wanted.is_empty() && normalize(answer) == wanted
}

fn levenshtein(a: &[char], b: &[char]) -> usize {
    if a.is_empty() {
        return b.len();
    }
    if b.is_empty() {
        return a.len();
    }
    let mut prev: Vec<usize> = (0..=b.len()).collect();
    let mut cur = vec![0usize; b.len() + 1];
    for (i, ca) in a.iter().enumerate() {
        cur[0] = i + 1;
        for (j, cb) in b.iter().enumerate() {
            let cost = usize::from(ca != cb);
            cur[j + 1] = (prev[j + 1] + 1).min(cur[j] + 1).min(prev[j] + cost);
        }
        std::mem::swap(&mut prev, &mut cur);
    }
    prev[b.len()]
}

/// Similarity in `0.0..=1.0` between two names/titles after
/// normalization: half edit-distance ratio, half token overlap.
pub fn similarity(a: &str, b: &str) -> f64 {
    let (a, b) = (normalize(a), normalize(b));
    if a.is_empty() || b.is_empty() {
        return 0.0;
    }
    if a == b {
        return 1.0;
    }
    let (ac, bc): (Vec<char>, Vec<char>) = (a.chars().collect(), b.chars().collect());
    let edit_ratio = 1.0 - levenshtein(&ac, &bc) as f64 / ac.len().max(bc.len()) as f64;
    let (at, bt): (Vec<&str>, Vec<&str>) = (a.split(' ').collect(), b.split(' ').collect());
    let shared = at.iter().filter(|t| bt.contains(t)).count();
    let token_ratio = shared as f64 / at.len().max(bt.len()) as f64;
    edit_ratio * 0.65 + token_ratio * 0.35
}

/// One scored candidate from [`rank_candidates`].
#[derive(Debug, Clone, PartialEq)]
pub struct ScoredCandidate {
    pub index: usize,
    pub score: f64,
}

/// Score every candidate against `query` in one batch call (the FFI
/// boundary is coarse by design), best first, ties keep input order.
pub fn rank_candidates(query: &str, candidates: &[&str]) -> Vec<ScoredCandidate> {
    let mut scored: Vec<ScoredCandidate> = candidates
        .iter()
        .enumerate()
        .map(|(index, c)| ScoredCandidate {
            index,
            score: similarity(query, c),
        })
        .collect();
    scored.sort_by(|x, y| {
        y.score
            .partial_cmp(&x.score)
            .unwrap_or(std::cmp::Ordering::Equal)
            .then(x.index.cmp(&y.index))
    });
    scored
}

/// Best candidate for `query`, if any scores above zero.
pub fn best_match(query: &str, candidates: &[&str]) -> Option<ScoredCandidate> {
    rank_candidates(query, candidates)
        .into_iter()
        .next()
        .filter(|c| c.score > 0.0)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn folds_accents_case_and_spacing() {
        assert_eq!(normalize("  Beyoncé   Knowles "), "beyonce knowles");
        assert_eq!(normalize("Sigur Rós"), "sigur ros");
        assert_eq!(normalize("İbrahim"), "ibrahim");
        assert_eq!(normalize("Straße"), "strasse");
        assert_eq!(normalize("Æsop"), "aesop");
        assert_eq!(normalize("a\t b\n c"), "a b c");
        assert_eq!(normalize(""), "");
        assert_eq!(normalize("   "), "");
    }

    #[test]
    fn non_latin_scripts_survive() {
        assert_eq!(
            normalize("\u{0417}\u{0435}\u{043c}\u{0444}\u{0438}\u{0440}\u{0430}"),
            "\u{0437}\u{0435}\u{043c}\u{0444}\u{0438}\u{0440}\u{0430}"
        );
        assert_eq!(normalize("Νίκος"), "νικος");
        assert_eq!(normalize("周杰倫"), "周杰倫");
        assert_eq!(normalize("अरिजीत सिंह"), "अरिजीत सिंह");
        assert_eq!(normalize("坂本龍一"), "坂本龍一");
    }

    #[test]
    fn exact_match_rules() {
        assert!(is_exact_match("Beyonce", "Beyoncé"));
        assert!(!is_exact_match("Beyoncé Knowles", "Beyoncé"));
        assert!(!is_exact_match("", ""));
        assert!(!is_exact_match("anything", "  "));
    }

    #[test]
    fn similarity_and_ranking() {
        assert_eq!(similarity("Daft Punk", "daft punk"), 1.0);
        assert_eq!(similarity("", "x"), 0.0);
        assert!(similarity("Daft Punk", "Daft Punks") > 0.7);
        assert!(similarity("Daft Punk", "Metallica") < 0.4);
        let cands = ["Metallica", "Daft Punk", "Daft Punks"];
        let ranked = rank_candidates("daft punk", &cands);
        assert_eq!(ranked[0].index, 1);
        assert_eq!(best_match("daft punk", &cands).unwrap().index, 1);
        assert!(best_match("", &cands).is_none());
        assert!(best_match("x", &[]).is_none());
    }
}
