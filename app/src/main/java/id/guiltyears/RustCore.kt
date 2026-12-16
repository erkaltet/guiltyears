package id.guiltyears

import com.music.bitchord.data.innertube.InnertubeParser
import com.music.bitchord.data.innertube.UploadedTracks
import com.music.bitchord.data.lyrics.EnhancedLrc
import com.music.bitchord.data.lyrics.LyricAlignment
import com.music.bitchord.data.lyrics.LyricLine
import com.music.bitchord.data.lyrics.MIN_GAP_MS
import com.music.bitchord.data.lyrics.TimedRun
import com.music.bitchord.data.lyrics.lineAlignments
import com.music.bitchord.data.lyrics.wordsFromRuns
import com.music.bitchord.data.model.ArtistNameIndex
import com.music.bitchord.data.model.ArtistRef
import com.music.bitchord.data.model.BrowseItem
import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.SearchResult
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.completeArtistCredits
import com.music.bitchord.data.rust.RustCoreHooks
import kotlinx.serialization.json.JsonObject
import org.json.JSONObject

/**
 * The GuiltyEars Rust core, wired into the app's real paths:
 * queue shuffle ordering, LRC lyrics parsing, and InnerTube search
 * page parsing. Installed once from the Application; the shared
 * data layer reaches it through [RustCoreHooks].
 *
 * Every entry point validates the core's answer and returns null
 * on anything unusable, which sends the caller down its Kotlin
 * path unchanged. The core is an accelerator with a seatbelt, not
 * a load-bearing wall: if the native library fails to load on some
 * device, the app behaves exactly as it did before it existed.
 */
object RustCore {

    fun install() {
        RustCoreHooks.lrcParser = ::parseLyrics
        RustCoreHooks.searchPageParser = ::parseSearchPage
    }

    /** Shuffled [indices] from the core, or null to shuffle in Kotlin. */
    fun shuffleIndices(indices: List<Int>): List<Int>? =
        runCatching { CoreBridge.shuffleIndices(indices, System.nanoTime()) }.getOrNull()

    // ---- Lyrics -------------------------------------------------------------

    /**
     * One LRC document through the core, mapped onto the app's line
     * model with the same post-processing the Kotlin parser applies:
     * word runs glued into syllable-timed words, duet voices laid
     * out on alternating sides, instrumental gaps kept only where
     * the silence is worth showing.
     */
    internal fun parseLyrics(lrc: String): List<LyricLine>? {
        val response = CoreBridge.parseLyrics(lrc) ?: return null
        val rawLines = response.optJSONArray("lines") ?: return null
        if (rawLines.length() == 0) return null

        val singers = ArrayList<String?>(rawLines.length())
        val parsed = ArrayList<LyricLine>(rawLines.length())
        for (i in 0 until rawLines.length()) {
            val line = rawLines.optJSONObject(i) ?: return null
            if (!line.has("time_ms") || line.isNull("text")) return null
            val timeMs = line.optLong("time_ms").coerceAtLeast(0L)
            val text = EnhancedLrc.decodeEntities(line.optString("text")).trim()
            val rawWords = line.optJSONArray("words")
            val runs = ArrayList<TimedRun>()
            if (rawWords != null) {
                for (j in 0 until rawWords.length()) {
                    val word = rawWords.optJSONObject(j) ?: return null
                    val start = word.optLong("time_ms").coerceAtLeast(0L)
                    val nextStart = rawWords.optJSONObject(j + 1)
                        ?.optLong("time_ms")?.coerceAtLeast(0L)
                    runs += TimedRun(
                        startMs = start,
                        endMs = nextStart ?: start,
                        raw = EnhancedLrc.decodeEntities(word.optString("raw")),
                    )
                }
            }
            singers += line.optStringOrNull("singer")
            parsed += LyricLine(
                timeMs = timeMs,
                text = text,
                words = if (runs.isEmpty()) emptyList() else wordsFromRuns(runs),
                alignment = if (line.optBoolean("alignment_end")) {
                    LyricAlignment.End
                } else {
                    LyricAlignment.Start
                },
            )
        }

        val sided = if (singers.none { it != null }) {
            parsed
        } else {
            val sides = lineAlignments(singers, emptyMap())
            parsed.mapIndexed { i, line ->
                if (singers[i] == null) line else line.copy(alignment = sides[i])
            }
        }

        val kept = sided.filterIndexed { index, line ->
            if (!line.isGap) return@filterIndexed true
            val next = sided.getOrNull(index + 1) ?: return@filterIndexed true
            next.timeMs - line.timeMs >= MIN_GAP_MS
        }
        val first = kept.firstOrNull() ?: return null
        return if (!first.isGap && first.timeMs >= MIN_GAP_MS) {
            listOf(LyricLine(0L, "")) + kept
        } else {
            kept
        }
    }

    // ---- Search -------------------------------------------------------------

    /**
     * One InnerTube search response through the core, mapped onto
     * the app's search rows. The core replicates the Kotlin
     * parser's classification (browse before track, promoted card
     * first, videos only on the Videos tab); the shell-side credit
     * completion and private-upload marking stay here, where the
     * app state they touch lives.
     */
    internal fun parseSearchPage(
        response: JsonObject,
        includeVideos: Boolean,
    ): InnertubeParser.SearchPage? {
        val parsed = CoreBridge.parseSearch(response.toString(), includeVideos) ?: return null
        val rawRows = parsed.optJSONArray("rows") ?: return null
        if (rawRows.length() == 0) return null

        val rows = ArrayList<SearchResult>(rawRows.length())
        for (i in 0 until rawRows.length()) {
            val row = rawRows.optJSONObject(i) ?: return null
            when (row.optString("kind")) {
                "top_track" -> songOf(row.optJSONObject("song") ?: return null)
                    ?.let { rows += SearchResult.TopTrack(it) }
                "track" -> songOf(row.optJSONObject("song") ?: return null)
                    ?.let { rows += SearchResult.Track(it) }
                "browse" -> {
                    val browseId = row.optStringOrNull("browse_id") ?: continue
                    val title = row.optString("title")
                    if (title.isBlank()) continue
                    rows += SearchResult.Browse(
                        BrowseItem(
                            browseId = browseId,
                            title = title,
                            subtitle = row.optString("subtitle"),
                            thumbnailUrl = row.optStringOrNull("thumbnail_url"),
                            type = runCatching {
                                BrowseType.valueOf(row.optString("browse_type"))
                            }.getOrDefault(BrowseType.OTHER),
                        ),
                    )
                }
                else -> return null
            }
        }
        if (rows.isEmpty()) return null
        return InnertubeParser.SearchPage(rows, parsed.optStringOrNull("continuation"))
    }

    private fun songOf(song: JSONObject): Song? {
        val videoId = song.optStringOrNull("video_id") ?: return null
        val title = song.optString("title")
        if (title.isBlank()) return null
        val statedArtists = ArrayList<ArtistRef>()
        song.optJSONArray("artists")?.let { artists ->
            for (i in 0 until artists.length()) {
                val artist = artists.optJSONObject(i) ?: continue
                val name = artist.optString("name")
                if (name.isNotBlank()) {
                    statedArtists += ArtistRef(name, artist.optStringOrNull("browse_id"))
                }
            }
        }
        ArtistNameIndex.record(statedArtists)
        if (song.optBoolean("private_upload")) UploadedTracks.mark(videoId)
        return Song(
            videoId = videoId,
            title = title,
            artist = song.optString("artist").ifBlank { "Unknown artist" },
            thumbnailUrl = song.optStringOrNull("thumbnail_url"),
            durationText = song.optStringOrNull("duration_text"),
            artistId = song.optStringOrNull("artist_id"),
            artists = completeArtistCredits(
                song.optStringOrNull("artist_segment").orEmpty(),
                statedArtists,
            ),
            albumId = song.optStringOrNull("album_id"),
            albumName = song.optStringOrNull("album_name"),
            isVideo = song.optBoolean("is_video"),
            isPodcast = song.optBoolean("is_podcast"),
            isExplicit = if (song.isNull("is_explicit")) {
                null
            } else {
                song.optBoolean("is_explicit")
            },
            setVideoId = song.optStringOrNull("set_video_id"),
            feedbackToken = song.optStringOrNull("feedback_token"),
        )
    }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
