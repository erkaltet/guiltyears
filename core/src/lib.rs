//! GuiltyEars core engine.
//!
//! Clean-room Rust core for the GuiltyEars Android music player.
//! Playback logic, queue, parsers, lyrics and transition planning
//! live here; the Android shell stays thin. The FFI boundary is
//! coarse: batches and state in, results out.

pub mod lyrics;
pub mod queue;
pub mod text;

/// Crate version, exposed for the Android shell's about screen.
pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_set() {
        assert!(!version().is_empty());
    }
}
