package com.music.bitchord.data.rust

import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.lyrics.LyricLine
import kotlinx.serialization.json.JsonObject

/**
 * Where the Android shell plugs the GuiltyEars Rust core into the
 * shared data layer.
 *
 * The core itself is a native library only the Android app carries,
 * so the shared module cannot call it directly — the same reason
 * `SpotifyLibrary.auth` and `Innertube.appLanguage` are lambdas the
 * app installs. Each hook is a whole batch operation (one LRC
 * document, one search page), never a per-frame or per-row call.
 *
 * A hook returning null — core missing, core error, result that
 * failed validation — means "use the Kotlin parser", and every
 * caller here does exactly that. Playback never depends on the
 * native library loading.
 */
object RustCoreHooks {

    /** Parses an LRC document into synced lines, or null to fall back. */
    @Volatile
    var lrcParser: ((String) -> List<LyricLine>?)? = null

    /**
     * Parses one InnerTube search response page, or null to fall
     * back. The second argument is the dedicated Videos tab.
     */
    @Volatile
    var searchPageParser: ((JsonObject, Boolean) -> InnertubeParser.SearchPage?)? = null
}
