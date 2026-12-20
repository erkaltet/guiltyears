package id.guiltyears.playback

import android.content.Context
import android.content.SharedPreferences
import id.guiltyears.data.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/**
 * A bounded queue snapshot for restoring playback after process death.
 *
 * Queue contents are serialized only when Media3 reports that the playlist
 * changed. The frequently changing index and position are stored separately as
 * primitives, so progress sampling never walks or serializes the song list.
 *
 * The encode itself runs on a background writer, coalesced: [saveQueue] is
 * called from the main thread on every timeline change, and a burst of
 * queue edits used to pay a full JSON encode of up to 76 tracks per edit,
 * on the thread drawing the player. Only the newest snapshot is encoded,
 * mirroring BoundedContextPersistence. [saveQueueImmediately] and the
 * clears stay synchronous — they mark boundaries a stale snapshot must
 * not cross — and bump a generation so a queued encode from before the
 * boundary is dropped rather than landing after it.
 */
object LastPlayed {

    class Snapshot(val songs: List<Song>, val index: Int, val positionMs: Long)

    private lateinit var prefs: SharedPreferences
    private val json = Json { ignoreUnknownKeys = true }

    private var writer: Executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "last-played-save").apply { isDaemon = true }
    }

    /** The newest snapshot waiting to be encoded, and the generation it belongs to. */
    private var pending: Pair<StoredQueue, Int>? = null
    private var pendingGeneration = 0L

    /** Bumped by every clear and synchronous write; see the class doc. */
    private var generation = 0L

    /**
     * Bumped by [savePlaybackState]. The scalars it writes are relative to
     * the newest queue window, so when a queued encode lands after them it
     * must not overwrite their index with the one captured at [saveQueue]
     * time — it writes the queue only and leaves the scalars standing.
     */
    private var scalarWrites = 0L

    /** Whether the writer is mid-encode; [load] waits for it. Guarded by `this`. */
    private var flushing = false

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    internal fun window(size: Int, index: Int): IntRange {
        if (size <= 0) return IntRange.EMPTY
        val safeIndex = index.coerceIn(0, size - 1)
        val start = (safeIndex - MAX_QUEUE_HISTORY).coerceAtLeast(0)
        return start until (safeIndex + 1 + KEEP_AHEAD).coerceAtMost(size)
    }

    /** Persist at most 25 previous entries, the current one, and 50 upcoming entries. */
    fun saveQueue(songs: List<Song>, index: Int) {
        if (songs.isEmpty()) {
            clear()
            return
        }
        val safeIndex = index.coerceIn(songs.indices)
        val bounds = window(songs.size, safeIndex)
        val stored = StoredQueue(
            tracks = songs.subList(bounds.first, bounds.last + 1).map { StoredTrack.from(it) },
        )
        val queued = synchronized(this) {
            val alreadyQueued = pending != null
            pending = stored to (safeIndex - bounds.first)
            pendingGeneration = generation
            alreadyQueued
        }
        if (!queued) writer.execute(::flushPending)
    }

    /** Encodes and stores whatever is newest; runs on the writer thread. */
    private fun flushPending() {
        val (next, startedAt, scalarsAtStart) = synchronized(this) {
            val snapshot = pending ?: return
            pending = null
            flushing = true
            Triple(snapshot, pendingGeneration, scalarWrites)
        }
        try {
            val encoded = runCatching {
                json.encodeToString(StoredQueue.serializer(), next.first)
            }.getOrNull() ?: return
            synchronized(this) {
                // A clear or synchronous boundary landed while encoding:
                // this snapshot is from before it and must not resurrect.
                if (startedAt != generation) return
                val edit = prefs.edit().putString(KEY_QUEUE, encoded)
                if (scalarsAtStart == scalarWrites) edit.putInt(KEY_INDEX, next.second)
                edit.apply()
            }
        } finally {
            synchronized(this) {
                flushing = false
                (this as Object).notifyAll()
            }
        }
    }

    /**
     * Lands a queued snapshot now, on the caller's thread. Only [load]
     * asks: a reader must see the newest queue, not the one before it.
     * That costs the encode [saveQueue] deferred, but only when a load
     * actually races a pending save, which the restore paths do once.
     */
    private fun flushPendingNow() {
        // Wait out a writer mid-encode first: its snapshot is already
        // taken off `pending`, and reading past it would hand back the
        // queue before the newest one.
        synchronized(this) {
            while (flushing) (this as Object).wait()
        }
        flushPending()
    }

    /**
     * Atomically replaces the restart snapshot and waits until it reaches disk.
     * Used at an explicit queue boundary, where restoring the queue from before
     * that boundary would be worse than the small cost of a synchronous write.
     */
    fun saveQueueImmediately(songs: List<Song>, index: Int, positionMs: Long) {
        synchronized(this) {
            generation += 1
            pending = null
        }
        if (songs.isEmpty()) {
            clearImmediately()
            return
        }
        val safeIndex = index.coerceIn(songs.indices)
        val bounds = window(songs.size, safeIndex)
        val stored = StoredQueue(
            tracks = songs.subList(bounds.first, bounds.last + 1).map { StoredTrack.from(it) },
        )
        val encoded = runCatching {
            json.encodeToString(StoredQueue.serializer(), stored)
        }.getOrNull() ?: return
        synchronized(this) {
            prefs.edit()
                .putString(KEY_QUEUE, encoded)
                .putInt(KEY_INDEX, safeIndex - bounds.first)
                .putLong(KEY_POSITION, positionMs.coerceAtLeast(0L))
                .commit()
        }
    }

    /** Update only cheap scalar state; this performs no queue conversion or JSON work. */
    fun savePlaybackState(index: Int, positionMs: Long) {
        synchronized(this) {
            scalarWrites += 1
            if (pending == null && !prefs.contains(KEY_QUEUE)) return
        }
        prefs.edit()
            .putInt(KEY_INDEX, index.coerceAtLeast(0))
            .putLong(KEY_POSITION, positionMs.coerceAtLeast(0L))
            .apply()
    }

    fun load(): Snapshot? {
        flushPendingNow()
        val raw = prefs.getString(KEY_QUEUE, null) ?: return null
        val stored = runCatching { json.decodeFromString<StoredQueue>(raw) }.getOrNull()
            ?: return null
        if (stored.tracks.isEmpty()) return null
        val songs = stored.tracks.map(StoredTrack::toSong)
        val index = if (prefs.contains(KEY_INDEX)) {
            prefs.getInt(KEY_INDEX, 0)
        } else {
            stored.legacyIndex ?: 0
        }
        val positionMs = if (prefs.contains(KEY_POSITION)) {
            prefs.getLong(KEY_POSITION, 0L)
        } else {
            stored.legacyPositionMs ?: 0L
        }
        return Snapshot(
            songs = songs,
            index = index.coerceIn(songs.indices),
            positionMs = positionMs.coerceAtLeast(0L),
        )
    }

    fun clear() {
        synchronized(this) {
            generation += 1
            pending = null
            prefs.edit().clear().apply()
        }
    }

    /** Remove a stale queue before another one is installed. */
    fun clearImmediately() {
        synchronized(this) {
            generation += 1
            pending = null
            prefs.edit().clear().commit()
        }
    }

    @Serializable
    private data class StoredQueue(
        val tracks: List<StoredTrack>,
        /** Compatibility with queue snapshots written before scalar state was separated. */
        val index: Int? = null,
        /** Compatibility with queue snapshots written before scalar state was separated. */
        val positionMs: Long? = null,
    ) {
        val legacyIndex: Int? get() = index
        val legacyPositionMs: Long? get() = positionMs
    }

    @Serializable
    private data class StoredTrack(
        val id: String,
        val title: String,
        val artist: String,
        val artwork: String? = null,
        val auto: Boolean = false,
        val tier: String? = null,
        val entryId: String? = null,
        val local: String? = null,
        val path: String? = null,
        val duration: String? = null,
        val album: String? = null,
        val explicit: Boolean? = null,
        val video: Boolean = false,
        val radio: String? = null,
        val source: String? = null,
        val sourceType: String? = null,
        val sourceId: String? = null,
    ) {
        fun toSong(): Song {
            val resolvedTier = when (tier) {
                "USER_QUEUE" -> _root_ide_package_.id.guiltyears.data.model.QueueTier.USER_QUEUE
                "CONTEXT" -> _root_ide_package_.id.guiltyears.data.model.QueueTier.CONTEXT
                "AUTOPLAY" -> _root_ide_package_.id.guiltyears.data.model.QueueTier.AUTOPLAY
                else -> if (auto) _root_ide_package_.id.guiltyears.data.model.QueueTier.AUTOPLAY else _root_ide_package_.id.guiltyears.data.model.QueueTier.CONTEXT
            }
            return Song(
                videoId = id,
                title = title,
                artist = artist,
                thumbnailUrl = artwork,
                durationText = duration,
                albumName = album,
                isExplicit = explicit,
                isVideo = video,
                queueTier = resolvedTier,
                queueEntryId = entryId,
                radioName = radio,
                playbackSource = source,
                playbackSourceType = sourceType?.let {
                    runCatching { _root_ide_package_.id.guiltyears.data.model.PlaybackSourceType.valueOf(it) }.getOrNull()
                },
                playbackSourceId = sourceId,
                localUri = local,
                localPath = path,
            )
        }

        companion object {
            fun from(song: Song) = StoredTrack(
                id = song.videoId,
                title = song.title,
                artist = song.artist,
                artwork = song.thumbnailUrl,
                auto = song.fromAutoplay,
                tier = song.queueTier.name,
                entryId = song.queueEntryId,
                local = song.localUri,
                path = song.localPath,
                duration = song.durationText,
                album = song.albumName,
                explicit = song.isExplicit,
                video = song.isVideo,
                radio = song.radioName,
                source = song.playbackSource,
                sourceType = song.playbackSourceType?.name,
                sourceId = song.playbackSourceId,
            )
        }
    }

    private const val KEEP_AHEAD = 50
    private const val PREFS_NAME = "guiltyears_last_played"
    private const val KEY_QUEUE = "queue"
    private const val KEY_INDEX = "index"
    private const val KEY_POSITION = "position"
}
