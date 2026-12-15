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

- `core/` — Rust workspace crate (the engine)
- `android/` — Android shell (Kotlin/Compose + Media3), added next
- `docs/` — architecture and feature spec

## Status

Wave 1 core done: `text` (normalization/matching), `queue`
(repeat/shuffle), `lyrics` (LRC + word timing), all unit-tested.
Android shell not started yet.
