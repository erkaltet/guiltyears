//! Transition planning: gapless and crossfade timing between tracks.
//!
//! Pure arithmetic over track timing/loudness metadata (from
//! [`crate::audio`] analysis or provider data); the shell executes
//! the plan with its player.

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct TrackTiming {
    pub duration_ms: u64,
    /// Quiet/fade-in head of the track.
    pub intro_ms: u64,
    /// Quiet/fade-out tail of the track.
    pub outro_ms: u64,
    /// Integrated loudness, if measured.
    pub loudness_lufs: Option<f32>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TransitionMode {
    Gapless,
    Crossfade { max_overlap_ms: u64 },
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct TransitionPlan {
    /// How long both tracks sound together.
    pub overlap_ms: u64,
    /// Position in the current track where the next one starts.
    pub start_next_at_ms: u64,
    pub fade_out_ms: u64,
    pub fade_in_ms: u64,
    /// Gain for the next track to match loudness, clamped to ±6 dB.
    pub next_gain_db: f32,
}

pub fn plan(current: &TrackTiming, next: &TrackTiming, mode: TransitionMode) -> TransitionPlan {
    let next_gain_db = match (current.loudness_lufs, next.loudness_lufs) {
        (Some(a), Some(b)) => (a - b).clamp(-6.0, 6.0),
        _ => 0.0,
    };
    match mode {
        TransitionMode::Gapless => TransitionPlan {
            overlap_ms: 0,
            start_next_at_ms: current.duration_ms,
            fade_out_ms: 0,
            fade_in_ms: 0,
            next_gain_db,
        },
        TransitionMode::Crossfade { max_overlap_ms } => {
            // Natural overlap: current's outro over next's intro,
            // bounded by the user cap and half of either track.
            let natural = current.outro_ms.saturating_add(next.intro_ms);
            let overlap = natural
                .min(max_overlap_ms)
                .min(current.duration_ms / 2)
                .min(next.duration_ms / 2);
            TransitionPlan {
                overlap_ms: overlap,
                start_next_at_ms: current.duration_ms.saturating_sub(overlap),
                fade_out_ms: overlap,
                fade_in_ms: overlap,
                next_gain_db,
            }
        }
    }
}

/// Cumulative start time of each track in a sequence under `mode`
/// (automix timeline). First track starts at 0.
pub fn plan_sequence(tracks: &[TrackTiming], mode: TransitionMode) -> Vec<u64> {
    let mut starts = Vec::with_capacity(tracks.len());
    let mut cursor = 0u64;
    for (i, track) in tracks.iter().enumerate() {
        starts.push(cursor);
        if let Some(next) = tracks.get(i + 1) {
            cursor += plan(track, next, mode).start_next_at_ms;
        }
    }
    starts
}

#[cfg(test)]
mod tests {
    use super::*;

    fn timing(duration: u64, intro: u64, outro: u64, lufs: Option<f32>) -> TrackTiming {
        TrackTiming {
            duration_ms: duration,
            intro_ms: intro,
            outro_ms: outro,
            loudness_lufs: lufs,
        }
    }

    #[test]
    fn gapless_is_exact() {
        let p = plan(
            &timing(200_000, 0, 5_000, Some(-14.0)),
            &timing(180_000, 3_000, 0, Some(-11.0)),
            TransitionMode::Gapless,
        );
        assert_eq!(p.overlap_ms, 0);
        assert_eq!(p.start_next_at_ms, 200_000);
        assert_eq!(p.next_gain_db, -3.0);
    }

    #[test]
    fn crossfade_uses_outro_plus_intro_capped() {
        let cur = timing(200_000, 0, 4_000, None);
        let next = timing(180_000, 2_000, 0, None);
        let p = plan(
            &cur,
            &next,
            TransitionMode::Crossfade {
                max_overlap_ms: 12_000,
            },
        );
        assert_eq!(p.overlap_ms, 6_000);
        assert_eq!(p.start_next_at_ms, 194_000);
        let capped = plan(
            &cur,
            &next,
            TransitionMode::Crossfade {
                max_overlap_ms: 3_000,
            },
        );
        assert_eq!(capped.overlap_ms, 3_000);
        // Short tracks: never overlap more than half.
        let short = plan(
            &timing(4_000, 0, 4_000, None),
            &timing(4_000, 4_000, 0, None),
            TransitionMode::Crossfade {
                max_overlap_ms: 12_000,
            },
        );
        assert_eq!(short.overlap_ms, 2_000);
    }

    #[test]
    fn gain_clamped_and_sequence() {
        let p = plan(
            &timing(100_000, 0, 0, Some(-20.0)),
            &timing(100_000, 0, 0, Some(-5.0)),
            TransitionMode::Gapless,
        );
        assert_eq!(p.next_gain_db, -6.0);
        let tracks = vec![
            timing(100_000, 0, 2_000, None),
            timing(100_000, 2_000, 2_000, None),
            timing(100_000, 2_000, 0, None),
        ];
        let starts = plan_sequence(
            &tracks,
            TransitionMode::Crossfade {
                max_overlap_ms: 12_000,
            },
        );
        assert_eq!(starts, vec![0, 96_000, 192_000]);
        assert!(plan_sequence(&[], TransitionMode::Gapless).is_empty());
    }
}
