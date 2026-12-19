package id.guiltyears.data

import id.guiltyears.data.model.Song
import id.guiltyears.data.model.TrackKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistDoctorTest {

    private fun classify(
        type: String?,
        artist: Boolean = false,
        album: Boolean = false,
        rowVideo: Boolean = false,
        episode: Boolean = false,
    ) = TrackClassifier.classify(type, artist, album, rowVideo, episode)

    @Test
    fun `catalogue and official video types classify directly`() {
        assertEquals(TrackKind.SONG, classify("MUSIC_VIDEO_TYPE_ATV"))
        assertEquals(TrackKind.MUSIC_VIDEO, classify("MUSIC_VIDEO_TYPE_OMV"))
        assertEquals(TrackKind.MUSIC_VIDEO, classify("MUSIC_VIDEO_TYPE_OFFICIAL_SOURCE_MUSIC"))
    }

    @Test
    fun `user upload needs a credit to count as music`() {
        assertEquals(TrackKind.MUSIC_VIDEO, classify("MUSIC_VIDEO_TYPE_UGC", artist = true))
        assertEquals(TrackKind.MUSIC_VIDEO, classify("MUSIC_VIDEO_TYPE_UGC", album = true))
        // A fan lyric video with no linked credit is unproven, not non-music.
        assertEquals(TrackKind.UNKNOWN, classify("MUSIC_VIDEO_TYPE_UGC"))
    }

    @Test
    fun `ordinary upload stamped as podcast episode is non-music only without credit`() {
        assertEquals(TrackKind.NON_MUSIC_VIDEO, classify("MUSIC_VIDEO_TYPE_PODCAST_EPISODE"))
        assertEquals(
            TrackKind.MUSIC_VIDEO,
            classify("MUSIC_VIDEO_TYPE_PODCAST_EPISODE", artist = true),
        )
        // A real episode row is listened to, never flagged.
        assertEquals(
            TrackKind.SONG,
            classify("MUSIC_VIDEO_TYPE_PODCAST_EPISODE", episode = true),
        )
    }

    @Test
    fun `unstated type stays conservative`() {
        assertEquals(TrackKind.NON_MUSIC_VIDEO, classify(null, rowVideo = true))
        assertEquals(TrackKind.MUSIC_VIDEO, classify(null, artist = true, rowVideo = true))
        assertEquals(TrackKind.SONG, classify(null, artist = true))
        assertEquals(TrackKind.UNKNOWN, classify(null))
    }

    private fun song(id: String, kind: TrackKind = TrackKind.SONG) = Song(
        videoId = id,
        title = "Title $id",
        artist = "Artist",
        thumbnailUrl = null,
        isVideo = kind == TrackKind.MUSIC_VIDEO || kind == TrackKind.NON_MUSIC_VIDEO,
        trackKind = kind,
    )

    @Test
    fun `diagnosis keeps first copy and splits kinds`() {
        val songs = listOf(
            song("a"),
            song("b", TrackKind.MUSIC_VIDEO),
            song("a"),
            song("vlog", TrackKind.NON_MUSIC_VIDEO),
            song("mystery", TrackKind.UNKNOWN),
            song("a"),
        )
        val diagnosis = PlaylistDoctor.diagnose(songs)
        assertEquals(6, diagnosis.total)
        assertEquals(2, diagnosis.duplicates.size)
        assertEquals(listOf("vlog"), diagnosis.nonMusicVideos.map { it.videoId })
        assertEquals(listOf("mystery"), diagnosis.unknown.map { it.videoId })
    }

    @Test
    fun `clean playlist diagnoses clean and backup lists ids`() {
        val songs = listOf(song("a"), song("b", TrackKind.MUSIC_VIDEO))
        assertTrue(PlaylistDoctor.diagnose(songs).isClean)
        val backup = PlaylistDoctor.backupText("My Playlist", songs)
        assertTrue(backup.startsWith("My Playlist\n2 tracks"))
        assertTrue("(a)" in backup && "(b)" in backup)
    }
}
