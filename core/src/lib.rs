//! GuiltyEars core engine.
//!
//! Clean-room Rust core for the GuiltyEars Android music player.
//! Playback logic, queue, parsers, lyrics and transition planning
//! live here; the Android shell stays thin. The FFI boundary is
//! coarse: batches and state in, results out.

pub mod audio;
pub mod cache;
pub mod ffi;
pub mod http;
pub mod innertube;
pub mod integrations;
pub mod lyrics;
pub mod model;
pub mod queue;
pub mod search_page;
pub mod scrobble;
pub mod text;
pub mod transition;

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
