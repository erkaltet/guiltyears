package id.guiltyears

import android.app.Application
import androidx.annotation.OptIn
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.media3.common.util.UnstableApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okhttp3.OkHttpClient
import id.guiltyears.auth.AuthStore
import id.guiltyears.data.DebugLog
import id.guiltyears.data.Http
import id.guiltyears.data.YouTubeThumbnailFallback
import id.guiltyears.data.lyrics.LyricsTranslation
import androidx.appcompat.app.AppCompatDelegate
import id.guiltyears.ui.player.AndroidPlayerHost
import id.guiltyears.ui.player.PlayerPlatform
import id.guiltyears.data.canvas.CanvasCache
import id.guiltyears.data.smb.SmbCoverFetcher
import id.guiltyears.data.webdav.WebDavCoilAuth
import id.guiltyears.data.canvas.SpotifyToken
import id.guiltyears.data.spotify.SpotifyLibrary
import id.guiltyears.playback.AudioCache
import id.guiltyears.playback.LastPlayed
import id.guiltyears.playback.BoundedContextPersistence
import id.guiltyears.playback.OriginalVersion
import id.guiltyears.data.innertube.Innertube
import id.guiltyears.data.innertube.AndroidStreamHooks
import id.guiltyears.data.scrobbling.LastFM
import id.guiltyears.data.scrobbling.ScrobbleRetry
import id.guiltyears.data.settings.AppSettings
import id.guiltyears.data.settings.SearchHistory
import id.guiltyears.data.sources.SourceRegistry
import id.guiltyears.data.stats.ArtistFacts
import id.guiltyears.data.stats.ListeningStats
import id.guiltyears.download.Downloads
import id.guiltyears.download.PlaylistSync
import androidx.work.Configuration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class GuiltyEarsApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    init {
        // SLF4J (through Ktor) has no provider here and says so on System.err, which
        // R8's Log stripping cannot reach. Only errors from its own setup in a release
        // build. In the constructor, ahead of the content providers that can reach it first.
        if (!BuildConfig.DEBUG) System.setProperty("slf4j.internal.verbosity", "ERROR")
    }

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        // Paling awal: kalau aplikasi crash, penyebabnya dicatat di dalam
        // aplikasi (CrashLog) biar bisa dikirim sekali tap pas dibuka lagi.
        CrashLog.install(this)
    }

    /** Asked for on first use rather than at launch; see [PlaylistSync.init]. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    private fun safeInit(step: String, block: () -> Unit) {
        runCatching(block).onFailure {
            android.util.Log.e("GuiltyEars", "startup step failed: $step", it)
        }
    }

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate() {
        super.onCreate()
        // Rename migration first: preference files still carrying the
        // pre-rename prefix move to the new names before anything opens one.
        safeInit("LegacyRenameMigration") { LegacyRenameMigration.migratePrefsFiles(this) }
        // The player is drawn by the shared UI module; this is what it reads
        // underneath — settings, the Canvas decoder, outputs, the party.
        safeInit("AndroidStreamHooks.installEarly") { AndroidStreamHooks.installEarly() }
        // The GuiltyEars Rust core: queue shuffle, LRC parsing and
        // search-page parsing run through it, each with its Kotlin
        // path as fallback. Installed before anything can search,
        // shuffle or ask for lyrics.
        safeInit("RustCore.install") { id.guiltyears.RustCore.install() }
        safeInit("PlayerPlatform.install") { PlayerPlatform.install(AndroidPlayerHost(this)) }
        safeInit("SpeedDialSetting") {
            id.guiltyears.ui.screens.SpeedDialSetting.enabled = AppSettings.homeSpeedDial
        }
        safeInit("AppUi.install") { id.guiltyears.ui.AppUi.install(id.guiltyears.ui.AndroidAppUiHost) }
        // The shared data layer (lyrics, the YouTube Music client) logs to
        // logcat on debug builds only, as the app's own DebugLog always has.
        safeInit("logging") {
            if (BuildConfig.DEBUG) {
                DebugLog.sink = DebugLog.Sink { level, tag, message, error ->
                    when (level) {
                        'D' -> android.util.Log.d(tag, message, error)
                        'I' -> android.util.Log.i(tag, message, error)
                        'W' -> android.util.Log.w(tag, message, error)
                        else -> android.util.Log.e(tag, message, error)
                    }
                }
            } else {
                // R8 strips android.util.Log from a release build (proguard-rules.pro);
                // this stops Media3 composing the lines it would have handed it.
                androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_OFF)
                // java.util.logging reaches logcat without android.util.Log, through
                // the handler Android installs on its root logger — the Discord
                // gateway's connection chatter went out that way.
                java.util.logging.LogManager.getLogManager().reset()
                java.util.logging.Logger.getLogger("").level = java.util.logging.Level.OFF
            }
        }
        // Compose re-votes the window's frame rate from dispatchDraw on every
        // frame (API 35+), and Samsung's View logs each vote together with a
        // stack walk of its caller: measured on an S22, 8,000 lines in two
        // minutes, two stack traces built on the main thread per frame. The app
        // asks for its refresh rate itself (MainActivity.applyPerformanceMode),
        // so those votes buy nothing — and they kept resetting that request.
        safeInit("ComposeUiFlags") { ComposeUiFlags.isAdaptiveRefreshRateEnabled = false }
        // The Spotify library and import live in the shared module; the tokens are the WebView's.
        safeInit("SpotifyLibrary.auth") {
            SpotifyLibrary.auth = SpotifyLibrary.Auth {
                SpotifyToken.accessToken()?.let { SpotifyLibrary.Tokens(it, SpotifyToken.clientToken()) }
            }
        }
        // The per-app language picker, which YouTube Music's `hl` follows.
        // Full tag (zh-Hant / zh-Hans preserved); Innertube maps to hl/gl.
        safeInit("Innertube.appLanguage") {
            Innertube.appLanguage = {
                runCatching { AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag() }.getOrNull()
            }
            migrateScriptOnlyAppLocale()
        }
        safeInit("LyricsTranslation.cacheDir") { LyricsTranslation.cacheDir = cacheDir }
        // PlaybackService shares this process, so seeding the cookie here means
        // stream resolution is authenticated from the first play onwards.
        authStore = AuthStore(this)
        // Opened off the main thread, alongside everything below: none of these
        // reads a setting or the session, and SourceRegistry's encrypted store is
        // the slowest open at startup. Started only once [AuthStore] exists,
        // because both encrypted stores share one keystore master key and a first
        // launch must not have two threads racing to create it. Joined before
        // onCreate returns so callers see SourceRegistry ready.
        val backgroundInit = thread(name = "startup-init") {
            safeInit("SourceRegistry.init") { SourceRegistry.init(this) }
        }
        // Migration-safe: an old single cookie becomes the first encrypted
        // session, while newer installs restore the profile the listener chose.
        safeInit("restoreSession") {
            val restoredSession = authStore.activeSession
            if (restoredSession != null && authStore.activeAccountId == null) {
                authStore.select(restoredSession.accountId, restoredSession.activeProfileId)
            }
            authStore.cookie = restoredSession?.cookie
            Innertube.cookie = restoredSession?.cookie
            // Which account that cookie actually acts as. Read here rather than on
            // demand so the answer is usually in hand before the first request needs
            // it: a play registered under the wrong account is indistinguishable, to
            // the listener, from one that was never registered at all. Fire and
            // forget — every caller works without it, just less precisely.
            if (restoredSession != null) {
                // After the cookie, never before: setting the cookie clears any
                // channel the last session was acting as, so restoring the choice
                // first would restore it into the value about to be wiped.
                restoredSession.profiles.firstOrNull { it.profileId == restoredSession.activeProfileId }
                    ?.let { Innertube.selectChannel(it.pageId, it.dataSyncId, it.authUser) }
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { Innertube.ensureSessionScope() }
                        .onFailure { android.util.Log.w("GuiltyEars", "ensureSessionScope failed", it) }
                }
            }
        }
        safeInit("AppSettings.init") { AppSettings.init(this, authStore) }
        // The durable scrobble queue: it has to be open before the first listen
        // can be accepted, and delivery starts from the flush below.
        safeInit("ScrobbleRetry.install") { ScrobbleRetry.install(this) }
        // After AppSettings: fetches Automix's models as soon as Automix is on,
        // rather than waiting for the first song it would mix.
        safeInit("KaraokeDevice.install") { id.guiltyears.playback.karaoke.KaraokeDevice.install(this) }
        safeInit("AutomixModels.install") { id.guiltyears.playback.smart.AutomixModels.install(this) }
        // Restores the addon token, so the first search after a process restart
        // doesn't have to attest the device again.
        safeInit("AddonAuth.init") { id.guiltyears.data.sources.addon.AddonAuth.init(this) }
        // Before anything resolves a track: an addon with `checkValidLossless`
        // is gated on this, and the gate reads "no" until it has looked.
        safeInit("LosslessOutput.init") { id.guiltyears.playback.audio.LosslessOutput.init(this) }
        // Listen Together was removed from GuiltyEars: no party is restored or joined.
        safeInit("SearchHistory.init") { SearchHistory.init(this) }
        safeInit("LastPlayed.init") { LastPlayed.init(this) }
        safeInit("BoundedContextPersistence.init") { BoundedContextPersistence.init(this) }
        safeInit("PartyPersonalQueueStash.init") { id.guiltyears.playback.PartyPersonalQueueStash.init(this) }
        // Which tracks the listener has reverted to YouTube's own upload. Read
        // by [Song.toMediaItem], so it has to be open before the restart
        // snapshot below is turned back into queue items.
        safeInit("OriginalVersion.init") { OriginalVersion.init(this) }
        // What's already saved to Downloads, and the playlist sync that reads
        // it. Both parsed on their own thread: [Downloads.init] decodes three
        // JSON blobs whose size follows the size of someone's download library,
        // and doing that between process start and the first frame is a cost
        // that only grows with use.
        val recordInit = thread(name = "startup-records") {
            safeInit("Downloads.init") { Downloads.init(this) }
        }
        // The device's own listening record. Opened here rather than in
        // PlaybackService because the Replay page reads it from the UI side and
        // both live in this process — one owner, one directory.
        safeInit("ListeningStats.init") { ListeningStats.init(this) }
        // After AppSettings, whose switch decides whether half of it runs.
        safeInit("ArtistFacts.init") { ArtistFacts.init(this) }
        // One cache directory can only be opened once per process, and
        // PlaybackService shares this one — so it's opened here, not there.
        safeInit("AudioCache.init") { AudioCache.init(this) }
        // The offscreen WebView that mints a Spotify access token from the
        // listener's own session cookie needs a Context, and nothing in the
        // suspend call chain that reaches it (a track's canvas lookup) has
        // one to hand — see SpotifyToken's doc for why.
        safeInit("SpotifyToken.init") { SpotifyToken.init(this) }
        // A sideloaded update is just a new APK over the old one, so app data —
        // including whatever the old build left in the image cache — survives
        // it untouched. Wipe that on the first launch of a higher versionCode so
        // a format change between builds can't serve stale bytes.
        val clearImageCache = runCatching { AppSettings.consumeVersionUpdate(BuildConfig.VERSION_CODE) }
            .getOrDefault(false)
        safeInit("recordInit.join") { recordInit.join() }
        // Deliberately still on the main thread: init registers a lifecycle
        // observer, and Android refuses addObserver off it. The join above is
        // what lets it read a record that is already loaded rather than racing
        // the decode.
        safeInit("PlaylistSync.init") { PlaylistSync.init(this) }
        // Before anything could run a scheduled backup: its worker reads the
        // account and the schedule this loads.
        safeInit("DriveBackup.init") { id.guiltyears.data.backup.DriveBackup.init(this) }
        // Initialize LastFM with saved settings if available
        safeInit("initLastfm") { initLastfm() }
        // The public "apps open right now" count; see Presence.
        safeInit("AndroidPresence.install") { id.guiltyears.data.presence.AndroidPresence.install(this) }
        safeInit("backgroundInit.join") { backgroundInit.join() }
        // Deferred off the critical launch path: none of these is needed before
        // the first frame renders. CanvasCache opens Media3's StandaloneDatabaseProvider
        // after AudioCache.init has finished so the two never race on exoplayer_internal.db.
        CoroutineScope(Dispatchers.IO).launch {
            safeInit("AndroidStreamHooks.initInnerTubeX") {
                AndroidStreamHooks.initInnerTubeX(this@GuiltyEarsApplication)
            }
            safeInit("CanvasCache.init") {
                CanvasCache.init(this@GuiltyEarsApplication)
            }
            if (clearImageCache) {
                runCatching {
                    SingletonImageLoader.get(this@GuiltyEarsApplication).let { loader ->
                        loader.memoryCache?.clear()
                        loader.diskCache?.clear()
                    }
                }.onFailure {
                    android.util.Log.e("GuiltyEars", "startup step failed: clearImageCache", it)
                }
            }
            runCatching {
                Downloads.reclaimOrphanedPackages(this@GuiltyEarsApplication)
            }.onFailure {
                android.util.Log.e("GuiltyEars", "startup step failed: reclaimOrphanedPackages", it)
            }
            runCatching {
                Downloads.reclaimOrphanedArtwork(this@GuiltyEarsApplication)
            }.onFailure {
                android.util.Log.e("GuiltyEars", "startup step failed: reclaimOrphanedArtwork", it)
            }
        }
        // Listens queued before the app was killed go out now rather than
        // waiting for the next play to trigger a flush. Off the joined thread:
        // a service that is slow to answer must not delay the first frame.
        safeInit("ScrobbleRetry.flushAsync") { ScrobbleRetry.flushAsync() }
    }

    /**
     * Coil's own transport, separate from [Http][id.guiltyears.data.Http]'s
     * playback-tuned client.
     *
     * Wikimedia (which serves signature art) answers generic clients with
     * HTTP 403 under its User-Agent policy, so every image request carries an
     * identifying agent. Anything else falls through to Coil's own fetchers.
     */
    private val coilHttpClient: OkHttpClient by lazy {
        // Artwork follows the same proxy route as the music it illustrates.
        // The transport client, since WebDAV covers carry their credential
        // per request (WebDavCoilAuth); and a dispatcher of its own, as
        // before, so a screen of artwork never queues audio requests.
        Http.transportClient.newBuilder()
            .dispatcher(okhttp3.Dispatcher())
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header(
                            "User-Agent",
                            "GuiltyEars/${BuildConfig.VERSION_NAME} (Android; +https://github.com/fikrichn/guiltyears)",
                        )
                        .build(),
                )
            }
            .build()
    }

    /**
     * Artwork loading, which was previously left entirely on Coil's defaults.
     *
     * The defaults aren't unreasonable, but the disk cache is sized at 2% of
     * free space — which on a full phone is the 10MB floor, a few screens of
     * covers, and covers are exactly the thing worth still having tomorrow.
     * Naming a directory alongside it keeps that cache somewhere identifiable
     * rather than in the process's temp dir.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            // Covers on the WebDAV server need the credential or every one
            // of them 401s — which reads as "this track has no artwork".
            // Coil's own transport never sees Http.client's interceptor, so
            // the header is attached per request instead. See WebDavCoilAuth.
            .components {
                add(WebDavCoilAuth())
                // A larger YouTube cover than the video has 404s; this
                // falls back to the size every video has. See the class.
                add(YouTubeThumbnailFallback())
                // Covers filed on the SMB share; anything else falls
                // through to Coil's own fetchers. See SmbCoverFetcher.
                add(SmbCoverFetcher.Factory())
                // Artist signatures are usually SVG, which Coil can't
                // decode without this. See ArtistSignatureRepository.
                add(SvgDecoder.Factory())
                // Wikimedia 403s Coil's default client; see [coilHttpClient].
                add(OkHttpNetworkFetcherFactory(callFactory = { coilHttpClient }))
            }
            .memoryCache {
                val am = getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                val heapMb = am?.memoryClass ?: 192
                val builder = MemoryCache.Builder()
                if (heapMb <= 256) {
                    // Cap image memory cache on 192MB-class devices so MediaCodecAudioRenderer
                    // and Compose have headroom without hitting OutOfMemoryError.
                    builder.maxSizeBytes(16L * 1024 * 1024)
                } else {
                    builder.maxSizePercent(context, 0.12)
                }
                builder.build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(48L * 1024 * 1024)
                    .build()
            }
            // Covers arriving with a hard cut read as the list flickering as
            // it scrolls; a short fade reads as them developing.
            .crossfade(200)
            .allowHardware(!emulatedGpu)
            .build()

    /**
     * Whether graphics here go through an emulator's GL translator rather than
     * a real GPU driver — see [newImageLoader].
     *
     * On BlueStacks (Android 9) uploading a hardware bitmap aborts the whole
     * process: the renderer turns a cover into a texture, the translator
     * answers GL_INVALID_ENUM, and hwui's own error check kills the app —
     * `glGenTextures error! GL_INVALID_ENUM`, from RenderThread, each time the
     * app came back to the foreground with a 640px cover to decode. Covers in
     * ordinary bitmaps never take that path.
     *
     * Asked of the driver on disk rather than of build properties, because
     * emulators spoof those — BlueStacks reports itself as a Qualcomm Galaxy
     * S22. `libEGL_emulation` is the AOSP emulator's translator, which no
     * phone ships.
     */
    private val emulatedGpu: Boolean by lazy {
        listOf("/vendor/lib64", "/vendor/lib", "/system/lib64", "/system/lib")
            .any { java.io.File("$it/egl/libEGL_emulation.so").exists() }
    }

    private fun initLastfm() {
        val sessionKey = AppSettings.lastfmSessionKey.value
        if (sessionKey.isBlank()) return
        val endpoint = AppSettings.lastfmEndpoint.value.ifBlank { LastFM.DEFAULT_API_ENDPOINT }
        val apiKey = AppSettings.lastfmApiKey.value.trim()
        val secret = AppSettings.lastfmSecret.value.trim()
        if (apiKey.isBlank() || secret.isBlank()) return
        LastFM.configure(
            endpoint = endpoint,
            apiKey = apiKey,
            secret = secret,
            sessionKey = sessionKey,
        )
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching { SingletonImageLoader.get(this).memoryCache?.clear() }
    }

    companion object {
        lateinit var authStore: AuthStore
            private set

        /**
         * One-time move from region-less script tags to regional ones.
         *
         * Early builds of the Simplified/Traditional picker stored `zh-Hant` /
         * `zh-Hans`. Android Views resolve those (script qualifiers), but the
         * shared Compose resources only match language + region — so Settings
         * read Traditional while the player read Simplified. Regional tags
         * match on both systems. Bare `zh` is left alone: it historically
         * meant Simplified.
         */
        private fun migrateScriptOnlyAppLocale() {
            val current = AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
            val replacement = when (current) {
                "zh-Hant" -> "zh-TW"
                "zh-Hans" -> "zh-CN"
                else -> return
            }
            AppCompatDelegate.setApplicationLocales(
                androidx.core.os.LocaleListCompat.forLanguageTags(replacement),
            )
        }
    }
}
