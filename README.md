# GuiltyEars

A lightweight Android music player with a Rust core.

Clean-room rewrite: features inspired by modern YouTube Music clients,
code written from scratch. No code copied from any existing client.

## Direction

- Android first.
- Rust core, aggressively: playback logic, queue, parsers, lyrics,
  audio analysis, transitions.
- Kotlin only as a thin shell for what must be Android: Media3,
  media session, notifications, permissions, UI.
- Kotlin side optimized too: R8, baseline profiles, split APKs per ABI,
  resource shrinking, lazy init, heavy optional modules on demand.
- Features are not cut for size; size is won by packaging and by
  moving hot work to Rust where measurements prove it helps.

## Layout

- `core/` — Rust crate (the engine), unit-tested, JSON FFI boundary
- `android/` — Android shell (Kotlin/Compose + Media3 + JNI shim)
- `docs/` — architecture and feature spec

## Status (honest)

| Area | State |
| --- | --- |
| Text normalization / matching (`core::text`) | done, tested |
| Play queue, repeat, deterministic shuffle (`core::queue`) | done, tested |
| LRC lyrics + word timing (`core::lyrics`) | done, tested |
| Domain model (`core::model`) | done |
| InnerTube-style search parser (`core::innertube`) | done vs hand-written fixtures; live service unverified |
| HTTP boundary + search client (`core::http`) | done offline (stub); shell transport + API key not wired |
| Cache policy LRU+TTL (`core::cache`) | done, tested |
| Scrobble payloads Last.fm/ListenBrainz (`core::scrobble`) | done, tested; sending needs user credentials |
| Transition planner (`core::transition`) | done, tested |
| PCM analysis: levels/loudness/tempo (`core::audio`) | done, synthetic-signal tests; coarse by design |
| JSON FFI boundary (`core::ffi`) | done, tested |
| Google sign-in / Spotify import / Discord presence | interface + stub only, needs user accounts/credentials |
| Android shell (Compose, Media3 service, JNI) | full UI: Home/Search/Library/Settings, mini-player, Now Playing + queue + synced lyrics; MediaController playback; local playlists/favorites/history; debug APK builds (15 MB, 3 ABIs) |
| Catalog content | sample tracks (labeled in-app) until live search is configured in Settings with the user's endpoint + API key; live results parse via core, streams not wired yet |
| Downloads, account sign-in | planned / stub |
| CI (fmt/clippy/test) | workflow written locally; push blocked until token gains workflow scope |

## License

MIT. See [LICENSE](LICENSE).
