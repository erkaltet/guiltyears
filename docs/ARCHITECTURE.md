# GuiltyEars architecture

## Principles

1. Clean-room: behavior specs come from public feature descriptions and
   our own requirements, never from copying another client's code,
   structure, or expression.
2. Rust core, thin Android shell. The JNI boundary is coarse: batches
   and state in, results out. No per-call chatter for tiny functions.
3. Measure, don't assume. A unit lives in Rust when benchmarks show it
   wins on CPU, memory, or size; otherwise it stays in Kotlin.
4. Features stay. Weight is cut by packaging (R8, baseline profiles,
   per-ABI splits, resource shrinking, optional heavy modules), not by
   dropping features.

## Layers

- `core` (Rust): queue/playback state machine, search/result parsing,
  lyrics parsing and sync, transition planning, audio analysis,
  caching policy, scrobbling payloads.
- `android` (Kotlin): Compose UI, Media3 player, media session,
  notifications, downloads via Android APIs, permissions.
- Optional modules: ML automix and heavy codecs ship on demand,
  not in the base APK.

## Feature spec (target parity, our own words)

Search and play YouTube Music; hi-res lossless sources with fallback;
gapless and crossfade; smart transitions/automix; offline downloads;
local library; background playback; account sign-in; Spotify import;
Discord presence; Last.fm/ListenBrainz scrobbling; pluggable sources;
proxy support; animated canvas; word-synced lyrics from multiple
providers; artwork-driven theming; per-network quality; playback
speed; skip silence; sleep timer; system EQ; bit-perfect USB DAC;
stats for nerds.
