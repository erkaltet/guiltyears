//! Basic PCM analysis: levels, approximate loudness, quiet
//! intro/outro detection, and coarse tempo from onset autocorrelation.
//!
//! Input is mono f32 PCM in `-1.0..=1.0` decoded by the shell. This
//! is deliberately simple DSP, not a mastering-grade analyzer:
//! loudness omits K-weighting, tempo is a rough estimate.

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct AudioStats {
    pub duration_ms: u64,
    pub rms: f32,
    pub peak: f32,
    pub crest_db: f32,
    /// Approximate integrated loudness (no K-weighting).
    pub loudness_lufs_approx: f32,
    pub silence_ratio: f32,
}

pub fn analyze_pcm(samples: &[f32], sample_rate: u32) -> AudioStats {
    if samples.is_empty() || sample_rate == 0 {
        return AudioStats {
            duration_ms: 0,
            rms: 0.0,
            peak: 0.0,
            crest_db: 0.0,
            loudness_lufs_approx: f32::NEG_INFINITY,
            silence_ratio: 1.0,
        };
    }
    let mut sum_sq = 0f64;
    let mut peak = 0f32;
    let mut silent = 0usize;
    for s in samples {
        sum_sq += (*s as f64) * (*s as f64);
        peak = peak.max(s.abs());
        if s.abs() < 0.001 {
            silent += 1;
        }
    }
    let mean_sq = sum_sq / samples.len() as f64;
    let rms = mean_sq.sqrt() as f32;
    AudioStats {
        duration_ms: samples.len() as u64 * 1000 / sample_rate as u64,
        rms,
        peak,
        crest_db: if rms > 0.0 && peak > 0.0 {
            20.0 * (peak / rms).log10()
        } else {
            0.0
        },
        loudness_lufs_approx: if mean_sq > 0.0 {
            (-0.691 + 10.0 * mean_sq.log10()) as f32
        } else {
            f32::NEG_INFINITY
        },
        silence_ratio: silent as f32 / samples.len() as f32,
    }
}

/// Quiet head/tail lengths: time until/after the signal first/last
/// exceeds `threshold_db` below peak, in 10 ms windows.
/// Returns `(intro_ms, outro_ms)`.
pub fn quiet_intro_outro_ms(samples: &[f32], sample_rate: u32, threshold_db: f32) -> (u64, u64) {
    if samples.is_empty() || sample_rate == 0 {
        return (0, 0);
    }
    let peak = samples.iter().fold(0f32, |m, s| m.max(s.abs()));
    if peak == 0.0 {
        let total = samples.len() as u64 * 1000 / sample_rate as u64;
        return (total, 0);
    }
    let threshold = peak * 10f32.powf(threshold_db / 20.0);
    let window = (sample_rate as usize / 100).max(1);
    let loud: Vec<bool> = samples
        .chunks(window)
        .map(|w| w.iter().any(|s| s.abs() >= threshold))
        .collect();
    let first = loud.iter().position(|l| *l).unwrap_or(0);
    let last = loud.iter().rposition(|l| *l).unwrap_or(0);
    let intro = first as u64 * 10;
    let outro = (loud.len() - 1 - last) as u64 * 10;
    (intro, outro)
}

/// Onset envelope: positive energy increase per 10 ms hop.
fn onset_envelope(samples: &[f32], sample_rate: u32) -> Vec<f32> {
    let hop = (sample_rate as usize / 100).max(1);
    let energies: Vec<f32> = samples
        .chunks(hop)
        .map(|w| w.iter().map(|s| s * s).sum::<f32>() / w.len() as f32)
        .collect();
    let mut env = Vec::with_capacity(energies.len());
    let mut prev = 0f32;
    for e in energies {
        env.push((e - prev).max(0.0));
        prev = e;
    }
    env
}

/// Coarse tempo estimate in BPM (40..=200) via autocorrelation of the
/// onset envelope. `None` when there is no clear periodicity.
pub fn estimate_tempo_bpm(samples: &[f32], sample_rate: u32) -> Option<f32> {
    let env = onset_envelope(samples, sample_rate);
    if env.len() < 100 || env.iter().all(|v| *v == 0.0) {
        return None;
    }
    let mean = env.iter().sum::<f32>() / env.len() as f32;
    let centered: Vec<f32> = env.iter().map(|v| v - mean).collect();
    // Hop is 10 ms; lag range for 200..40 BPM is 30..150 hops.
    let (min_lag, max_lag) = (30usize, 150usize.min(centered.len() / 2));
    if max_lag <= min_lag {
        return None;
    }
    let mut best: Option<(usize, f32)> = None;
    for lag in min_lag..=max_lag {
        let score: f32 = centered
            .iter()
            .zip(centered.iter().skip(lag))
            .map(|(a, b)| a * b)
            .sum::<f32>()
            / (centered.len() - lag) as f32;
        if best.map(|(_, s)| score > s).unwrap_or(true) {
            best = Some((lag, score));
        }
    }
    let (lag, score) = best?;
    if score <= 0.0 {
        return None;
    }
    Some(6000.0 / lag as f32)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sine(freq: f32, secs: f32, rate: u32, amp: f32) -> Vec<f32> {
        (0..(secs * rate as f32) as usize)
            .map(|i| amp * (2.0 * std::f32::consts::PI * freq * i as f32 / rate as f32).sin())
            .collect()
    }

    #[test]
    fn levels_of_sine_and_silence() {
        let s = sine(440.0, 1.0, 8000, 0.5);
        let stats = analyze_pcm(&s, 8000);
        assert_eq!(stats.duration_ms, 1000);
        assert!((stats.peak - 0.5).abs() < 0.01);
        assert!((stats.rms - 0.3536).abs() < 0.01);
        assert!(stats.loudness_lufs_approx < -8.0 && stats.loudness_lufs_approx > -11.0);
        let silent = analyze_pcm(&vec![0.0; 8000], 8000);
        assert_eq!(silent.silence_ratio, 1.0);
        assert!(silent.loudness_lufs_approx.is_infinite());
        assert_eq!(analyze_pcm(&[], 8000).duration_ms, 0);
    }

    #[test]
    fn intro_outro_detection() {
        let rate = 8000;
        let mut s = vec![0.0f32; rate as usize]; // 1s silence
        s.extend(sine(440.0, 2.0, rate, 0.5));
        s.extend(vec![0.0f32; rate as usize / 2]); // 0.5s silence
        let (intro, outro) = quiet_intro_outro_ms(&s, rate, -40.0);
        assert!((900..=1100).contains(&intro), "intro={intro}");
        assert!((400..=600).contains(&outro), "outro={outro}");
    }

    #[test]
    fn tempo_of_click_track() {
        let rate = 8000u32;
        let mut s = vec![0.0f32; rate as usize * 8];
        // Click every 0.5 s = 120 BPM, short decaying burst.
        for beat in 0..16 {
            let start = beat * rate as usize / 2;
            for i in 0..200 {
                if start + i < s.len() {
                    s[start + i] = 0.9 * (-(i as f32) / 40.0).exp();
                }
            }
        }
        let bpm = estimate_tempo_bpm(&s, rate).expect("tempo");
        assert!((bpm - 120.0).abs() <= 4.0, "bpm={bpm}");
        assert!(estimate_tempo_bpm(&vec![0.0; 8000], rate).is_none());
    }
}
