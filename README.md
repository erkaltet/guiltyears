<p align="center">
  <img src="docs/assets/guiltyears-icon-source.webp" alt="GuiltyEars icon" width="160">
</p>

# GuiltyEars

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/github/license/erkaltet/guiltyears" alt="License: GPL-3.0"></a>
  <a href="https://github.com/erkaltet/guiltyears/releases"><img src="https://img.shields.io/github/v/release/erkaltet/guiltyears" alt="Latest release"></a>
  <a href="https://github.com/erkaltet/guiltyears/releases"><img src="https://img.shields.io/github/downloads/erkaltet/guiltyears/total" alt="Downloads"></a>
  <a href="https://github.com/erkaltet/guiltyears/stargazers"><img src="https://img.shields.io/github/stars/erkaltet/guiltyears" alt="Stars"></a>
  <a href="https://github.com/erkaltet/guiltyears/actions"><img src="https://img.shields.io/github/actions/workflow/status/erkaltet/guiltyears/release.yml" alt="Release build"></a>
</p>


A lightweight Android music player (`id.guiltyears`), forked from
[BitChord](https://github.com/kushagrasinghx/BitChord), with a
horned-headphones identity: headphones for the ears, devil horns and tail
for the guilt, magenta for Mommy.

GuiltyEars streams from YouTube Music out of the box — no Google sign-in,
no manual endpoint or API-key setup. Search, browse, and playback run on
an anonymously minted visitor session. Signing in is optional and only
adds personalization (your playlists, likes, and history).

The priority is how light it feels on the phone: smooth scrolling and low
CPU/GPU use while playing, even if the APK itself is not small.

## Features

- **Anonymous YouTube Music** — search, browse, and stream without an
  account; optional Google sign-in for personalization.
- **Music-only Library** — your saved music playlists, without regular
  YouTube video playlists mixed in.
- **Synced lyrics** — line-synced LRC lyrics, with translation support.
- **Downloads and offline playback** — save tracks and playlists for
  offline listening, with an audio cache for streamed songs.
- **Playback tools** — queue with shuffle, crossfade, equalizer, sleep
  timer with fade-out, and autoplay.
- **Local music** — play audio files from folders on the device alongside
  streamed tracks.
- **Spotify import** — bring your Spotify playlists in (import only;
  playback still comes from YouTube).
- **Scrobbling** — optional Last.fm and ListenBrainz scrobbling.
- **Discord presence** — optional, shows what you are listening to.
- **Home-screen widget and Quick Settings tile** for playback control.
- **Fast start** — a short logo splash (~0.9 s) and straight into the app.

Features that need an account (Google, Spotify, Last.fm, ListenBrainz,
Discord) are all optional; the player works without any of them.

## Screenshots

<!-- Drop the files into docs/screenshots/ and uncomment the table below.
     Expected files: home.png, player.png, library.png, lyrics.png

| Home | Player | Library | Lyrics |
| --- | --- | --- | --- |
| ![Home](docs/screenshots/home.png) | ![Player](docs/screenshots/player.png) | ![Library](docs/screenshots/library.png) | ![Lyrics](docs/screenshots/lyrics.png) |

-->

_Screenshots coming soon._

## Rust core

`core/` is the GuiltyEars Rust core (text, queue, lyrics, InnerTube search
parsing, cache, scrobble, transition, and audio helpers behind a JSON
FFI). Prebuilt `libguiltyears_core.so` per ABI ships in
`app/src/main/jniLibs/<abi>/`, bridged by `id.guiltyears.CoreBridge`
(`app/src/main/cpp/guiltyears_jni_bridge.cpp`). Queue shuffle, LRC lyrics
parsing, and InnerTube search-page parsing run through it, each with the
Kotlin path as fallback.

## Build

- JDK 21, Android SDK platform 37.0 (and 36 for shared modules), NDK r27.
- Slim installable build (R8 + resource shrinking, debug-signed):
  `./gradlew :app:assembleProdBenchmark`
- Per-ABI APKs land in `app/build/outputs/apk/prod/benchmark/`;
  arm64-v8a is the one for most current phones.
- Debug build: `./gradlew :app:assembleProdDebug`

Release signing uses a private keystore that is not part of this
repository; debug and benchmark builds are debug-signed.

## Status

GuiltyEars is under active development and the repository is private for
now. Expect rough edges; features and UI are still changing.

## License

GuiltyEars is free software licensed under the
[GNU General Public License v3.0](LICENSE).

GuiltyEars is a fork of [BitChord](https://github.com/kushagrasinghx/BitChord),
which is also licensed under GPL-3.0, with modifications for GuiltyEars'
identity, performance, and feature set. Third-party libraries keep their
own licenses.
