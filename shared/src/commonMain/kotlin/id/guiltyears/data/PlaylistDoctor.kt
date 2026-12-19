package id.guiltyears.data

import id.guiltyears.data.model.Song
import id.guiltyears.data.model.TrackKind

/**
 * Conservative track classification + playlist diagnosis, from data already
 * in the playlist response. No extra request per track — that is the whole
 * point: a playlist page already states each row's `musicVideoType` and
 * whether its credits link to artist/album pages.
 *
 * The bias is deliberate: when the response doesn't prove a row is an
 * ordinary (non-music) video, it lands in [TrackKind.UNKNOWN] and stays
 * playable. Only a row YouTube itself types as a non-music upload, with no
 * artist or album credit behind it, is called [TrackKind.NON_MUSIC_VIDEO].
 * Title, thumbnail shape and duration are never used — all three lie.
 */
object TrackClassifier {

    /**
     * @param musicVideoType YouTube's raw `musicVideoType`, null when unstated.
     * @param hasArtistCredit the row's credit links to an artist page.
     * @param hasAlbumCredit the row's credit links to an album page.
     * @param rowSaysVideo the row's own type word said "Video" (search All tab).
     * @param isPodcastEpisode a real podcast episode row; never a video here.
     */
    fun classify(
        musicVideoType: String?,
        hasArtistCredit: Boolean,
        hasAlbumCredit: Boolean,
        rowSaysVideo: Boolean = false,
        isPodcastEpisode: Boolean = false,
    ): TrackKind {
        if (isPodcastEpisode) return TrackKind.SONG
        val credited = hasArtistCredit || hasAlbumCredit
        return when (musicVideoType) {
            // Catalogue audio track.
            "MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK" -> TrackKind.SONG
            // Official music video, and official-source music uploads.
            "MUSIC_VIDEO_TYPE_OMV", "MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC" ->
                TrackKind.MUSIC_VIDEO
            // User uploads: lyric videos, covers, live cuts — music when a
            // credit backs them, unproven when nothing does.
            "MUSIC_VIDEO_TYPE_UGC" ->
                if (credited) TrackKind.MUSIC_VIDEO else TrackKind.UNKNOWN
            // YouTube stamps ordinary uploads that reach a music surface with
            // the podcast-episode type. With an artist credit it is a music
            // upload wearing that stamp; without one it is the vlog/gameplay/
            // tutorial that wandered into the playlist.
            "MUSIC_VIDEO_TYPE_PODCAST_EPISODE" ->
                if (credited) TrackKind.MUSIC_VIDEO else TrackKind.NON_MUSIC_VIDEO
            // Unstated: a row that calls itself a video and credits nobody is
            // an ordinary video; anything else is merely unproven.
            else -> when {
                rowSaysVideo && !credited -> TrackKind.NON_MUSIC_VIDEO
                rowSaysVideo -> TrackKind.MUSIC_VIDEO
                credited -> TrackKind.SONG
                else -> TrackKind.UNKNOWN
            }
        }
    }
}

/** What [PlaylistDoctor.diagnose] found, index-aligned with nothing — rows, not positions. */
data class PlaylistDiagnosis(
    val total: Int,
    /** Extra copies of a videoId already in the playlist; the first copy is kept. */
    val duplicates: List<Song>,
    /** Rows classified [TrackKind.NON_MUSIC_VIDEO]. */
    val nonMusicVideos: List<Song>,
    /** Rows the response didn't prove either way; playable, review-only. */
    val unknown: List<Song>,
) {
    val isClean: Boolean
        get() = duplicates.isEmpty() && nonMusicVideos.isEmpty() && unknown.isEmpty()
}

object PlaylistDoctor {

    fun diagnose(songs: List<Song>): PlaylistDiagnosis {
        val seen = HashSet<String>()
        val duplicates = ArrayList<Song>()
        for (song in songs) {
            // Local files can share a synthetic id scheme; only remote rows
            // dedupe by videoId. A row with no id at all can't be judged.
            if (song.localUri == null && song.videoId.isNotBlank() && !seen.add(song.videoId)) {
                duplicates.add(song)
            }
        }
        return PlaylistDiagnosis(
            total = songs.size,
            duplicates = duplicates,
            nonMusicVideos = songs.filter { it.trackKind == TrackKind.NON_MUSIC_VIDEO },
            unknown = songs.filter { it.trackKind == TrackKind.UNKNOWN },
        )
    }

    /**
     * A plain-text backup of the playlist as it stands — title, then one
     * numbered line per row with its videoId, so the list can be rebuilt by
     * hand or by another tool. Pure string work; sharing it is the caller's.
     */
    fun backupText(playlistTitle: String, songs: List<Song>): String = buildString {
        appendLine(playlistTitle)
        appendLine("${songs.size} tracks")
        appendLine()
        songs.forEachIndexed { index, song ->
            append(index + 1)
            append(". ")
            append(song.title)
            if (song.artist.isNotBlank()) {
                append(" — ")
                append(song.artist)
            }
            if (song.localUri == null && song.videoId.isNotBlank()) {
                append(" (")
                append(song.videoId)
                append(')')
            }
            appendLine()
        }
    }
}
