package id.guiltyears

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0,
    val streamUrl: String = "",
    val artworkUrl: String? = null,
    val sample: Boolean = false,
    val lyricsLrc: String = "",
) {
    val playable: Boolean get() = streamUrl.isNotBlank()
}

data class Playlist(val name: String, val trackIds: List<String> = emptyList())

data class AppSettings(
    val wifiQuality: String = "Tinggi",
    val mobileQuality: String = "Sedang",
    val crossfadeSec: Int = 0,
    val accent: String = "Magenta",
    val searchEndpoint: String = "",
    val searchApiKey: String = "",
    val animatedCanvas: Boolean = true,
    val artworkTheme: Boolean = true,
    val skipSilence: Boolean = false,
    val playbackSpeed: Float = 1f,
    val proxyType: String = "Off",
    val proxyHost: String = "",
    val proxyPort: String = "",
    val listenBrainzToken: String = "",
    val lastFmApiKey: String = "",
    val lastFmSecret: String = "",
    val lastFmSession: String = "",
    val googleAccount: String = "",
    val spotifyAccount: String = "",
    val discordAccount: String = "",
    val losslessSource: String = "",
)

data class LibraryData(
    val favorites: List<String> = emptyList(),
    val history: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val downloads: List<Track> = emptyList(),
    val localTracks: List<Track> = emptyList(),
)

data class SearchOutcome(
    val tracks: List<Track> = emptyList(),
    val albums: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val live: Boolean = false,
    val message: String = "",
)

data class LyricLine(val timeMs: Long, val text: String)

/** Demo catalog. Clearly sample data until live search/stream is wired. */
object SampleCatalog {
    private fun lyrics(title: String): String = buildString {
        val lines = listOf(
            "Midnight humming through the wire",
            "Guilty ears and a quiet fire",
            "Every shadow learns the tune",
            "We keep dancing past the moon",
            "Turn it up, let the silence break",
            "Every heartbeat leaves a trace",
            title,
            "And the night keeps playing on",
        )
        lines.forEachIndexed { i, line ->
            val sec = i * 12
            append("[%02d:%02d.00]%s\n".format(sec / 60, sec % 60, line))
        }
    }

    val tracks: List<Track> = listOf(
        "Midnight Static" to "Velvet Circuit",
        "Guilty Pleasure" to "Nocturne Club",
        "Neon Confession" to "Velvet Circuit",
        "Slow Motion Heart" to "Auralune",
        "Bassline Apology" to "Kuping Berdosa",
        "Velvet Thunder" to "Nocturne Club",
        "Afterglow Avenue" to "Auralune",
        "Encore in the Dark" to "Velvet Circuit",
    ).mapIndexed { i, (title, artist) ->
        Track(
            id = "sample-${i + 1}",
            title = title,
            artist = artist,
            album = "GuiltyEars Sample",
            durationMs = 372_000,
            streamUrl = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-${i + 1}.mp3",
            sample = true,
            lyricsLrc = lyrics(title),
        )
    }

    fun byId(id: String): Track? = tracks.firstOrNull { it.id == id }
}
