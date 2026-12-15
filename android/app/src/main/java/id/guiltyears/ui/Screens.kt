package id.guiltyears.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.guiltyears.PlayerUiState
import id.guiltyears.PlayerViewModel
import id.guiltyears.SampleCatalog
import id.guiltyears.Track

@Composable
fun SearchScreen(state: PlayerUiState, vm: PlayerViewModel) {
    var query by remember { mutableStateOf("") }
    var addTarget by remember { mutableStateOf<Track?>(null) }
    Column(Modifier.fillMaxSize()) {
        Text(
            "Search",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(16.dp),
        )
        Row(
            Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Lagu, album, artis…") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.search(query) }) { Text("Cari") }
        }
        if (state.searching) {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        if (state.search.message.isNotBlank()) {
            Text(
                state.search.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (state.search.artists.isNotEmpty()) {
                item { SectionTitle("Artis") }
                items(state.search.artists) { artist ->
                    Text(artist, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }
            if (state.search.albums.isNotEmpty()) {
                item { SectionTitle("Album") }
                items(state.search.albums) { album ->
                    Text(album, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
            }
            if (state.search.tracks.isNotEmpty()) {
                item { SectionTitle("Lagu") }
                itemsIndexed(state.search.tracks) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrent = state.current?.id == track.id,
                        isFavorite = track.id in state.library.favorites,
                        onClick = { vm.playTracks(state.search.tracks, index) },
                        onFavorite = { vm.toggleFavorite(track.id) },
                        onAddToPlaylist = { addTarget = track },
                    )
                }
            }
        }
    }
    addTarget?.let { track ->
        AddToPlaylistDialog(state, vm, track) { addTarget = null }
    }
}

@Composable
fun AddToPlaylistDialog(
    state: PlayerUiState,
    vm: PlayerViewModel,
    track: Track,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah ke playlist") },
        text = {
            Column {
                state.library.playlists.forEach { playlist ->
                    TextButton(
                        onClick = {
                            vm.addToPlaylist(playlist.name, track.id)
                            onDismiss()
                        },
                    ) { Text(playlist.name) }
                }
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = { Text("Playlist baru") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (newName.isNotBlank()) {
                        vm.createPlaylist(newName.trim())
                        vm.addToPlaylist(newName.trim(), track.id)
                    }
                    onDismiss()
                },
            ) { Text("Buat & tambah") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
fun LibraryScreen(state: PlayerUiState, vm: PlayerViewModel) {
    var newPlaylist by remember { mutableStateOf("") }
    var openPlaylist by remember { mutableStateOf<String?>(null) }
    val favorites = state.library.favorites.mapNotNull { SampleCatalog.byId(it) }
    val history = state.library.history.mapNotNull { SampleCatalog.byId(it) }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                "Library",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(16.dp),
            )
        }
        item { SectionTitle("Playlist") }
        item {
            Row(
                Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newPlaylist,
                    onValueChange = { newPlaylist = it },
                    placeholder = { Text("Nama playlist baru") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        vm.createPlaylist(newPlaylist.trim())
                        newPlaylist = ""
                    },
                ) { Text("Buat") }
            }
        }
        items(state.library.playlists) { playlist ->
            val tracks = playlist.trackIds.mapNotNull { SampleCatalog.byId(it) }
            Card(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable {
                        openPlaylist = if (openPlaylist == playlist.name) null else playlist.name
                    },
                colors = CardDefaults.cardColors(containerColor = InkCard),
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, fontWeight = FontWeight.Bold)
                        Text(
                            "${tracks.size} lagu",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (tracks.isNotEmpty()) {
                        IconButton(onClick = { vm.playTracks(tracks, 0) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Putar playlist")
                        }
                    }
                    IconButton(onClick = { vm.deletePlaylist(playlist.name) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Hapus playlist")
                    }
                }
                if (openPlaylist == playlist.name) {
                    tracks.forEachIndexed { index, track ->
                        Row(
                            Modifier.padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.weight(1f)) {
                                TrackRow(
                                    track = track,
                                    isCurrent = state.current?.id == track.id,
                                    isFavorite = track.id in state.library.favorites,
                                    onClick = { vm.playTracks(tracks, index) },
                                    onFavorite = { vm.toggleFavorite(track.id) },
                                )
                            }
                            IconButton(
                                onClick = { vm.removeFromPlaylist(playlist.name, track.id) },
                            ) { Icon(Icons.Filled.Close, contentDescription = "Keluarkan") }
                        }
                    }
                }
            }
        }
        item { SectionTitle("Favorit") }
        if (favorites.isEmpty()) {
            item {
                Text(
                    "Belum ada favorit. Ketuk ikon hati di lagu mana pun.",
                    Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(favorites) { index, track ->
            TrackRow(
                track = track,
                isCurrent = state.current?.id == track.id,
                isFavorite = true,
                onClick = { vm.playTracks(favorites, index) },
                onFavorite = { vm.toggleFavorite(track.id) },
            )
        }
        item { SectionTitle("Riwayat") }
        if (history.isEmpty()) {
            item {
                Text(
                    "Belum ada riwayat putar.",
                    Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        itemsIndexed(history) { index, track ->
            TrackRow(
                track = track,
                isCurrent = state.current?.id == track.id,
                isFavorite = track.id in state.library.favorites,
                onClick = { vm.playTracks(history, index) },
                onFavorite = { vm.toggleFavorite(track.id) },
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SettingsScreen(state: PlayerUiState, vm: PlayerViewModel) {
    val settings = state.library.settings
    var endpoint by remember(settings.searchEndpoint) { mutableStateOf(settings.searchEndpoint) }
    var apiKey by remember(settings.searchApiKey) { mutableStateOf(settings.searchApiKey) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp)) {
        item {
            Text(
                "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))
        }
        item {
            Text("Kualitas Wi-Fi", fontWeight = FontWeight.Bold)
            ChoiceRow(listOf("Rendah", "Sedang", "Tinggi", "Lossless"), settings.wifiQuality) {
                vm.updateSettings(settings.copy(wifiQuality = it))
            }
            Spacer(Modifier.height(12.dp))
            Text("Kualitas data seluler", fontWeight = FontWeight.Bold)
            ChoiceRow(listOf("Rendah", "Sedang", "Tinggi"), settings.mobileQuality) {
                vm.updateSettings(settings.copy(mobileQuality = it))
            }
            Spacer(Modifier.height(16.dp))
            Text("Crossfade: ${settings.crossfadeSec} detik", fontWeight = FontWeight.Bold)
            Slider(
                value = settings.crossfadeSec.toFloat(),
                onValueChange = { vm.updateSettings(settings.copy(crossfadeSec = it.toInt())) },
                valueRange = 0f..12f,
                steps = 11,
            )
            Text(
                "Tersimpan; mesin transisi core sudah siap, penerapan ke playback menyusul.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Text("Warna aksen", fontWeight = FontWeight.Bold)
            ChoiceRow(listOf("Magenta", "Violet", "Amber"), settings.accent) {
                vm.updateSettings(settings.copy(accent = it))
            }
            Spacer(Modifier.height(24.dp))
            HorizontalDivider()
            Spacer(Modifier.height(16.dp))
            Text("Search live", fontWeight = FontWeight.Bold)
            Text(
                "Isi endpoint InnerTube dan API key milikmu untuk search live. " +
                    "Tanpa ini, Search memakai katalog sample.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = endpoint,
                onValueChange = { endpoint = it },
                label = { Text("Endpoint") },
                placeholder = { Text("https://…/youtubei/v1") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = { apiKey = it },
                label = { Text("API key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    vm.updateSettings(
                        settings.copy(searchEndpoint = endpoint.trim(), searchApiKey = apiKey.trim()),
                    )
                },
            ) { Text("Simpan konfigurasi search") }
            Spacer(Modifier.height(24.dp))
            Text(
                "GuiltyEars · Rust core ${state.coreVersion}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSelected) MaterialTheme.colorScheme.primary else InkCard,
                modifier = Modifier.clickable { onSelect(option) },
            ) {
                Text(
                    option,
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
fun MiniPlayer(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onOpen: () -> Unit,
) {
    val track = state.current ?: return
    Surface(color = InkCard, modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Column {
            val fraction = if (state.durationMs > 0) {
                (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
            } else 0f
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.primary),
            )
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(track, 44, corner = 4)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggle) {
                    Icon(
                        if (state.isPlaying) IconPause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Jeda" else "Putar",
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(IconSkipNext, contentDescription = "Berikutnya")
                }
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

@Composable
fun NowPlayingScreen(state: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    val track = state.current ?: return
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.takeIf { it > 0 } ?: track.durationMs

    Surface(color = InkBlack, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Tutup")
                }
                Spacer(Modifier.weight(1f))
                Text("Now Playing", fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.toggleFavorite(track.id) }) {
                    Icon(
                        if (track.id in state.library.favorites) Icons.Filled.Favorite
                        else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorit",
                        tint = if (track.id in state.library.favorites) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (showLyrics) {
                LyricsView(state, Modifier.weight(1f))
            } else if (showQueue) {
                QueueView(state, vm, Modifier.weight(1f))
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Artwork(track, 300, corner = 8)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                track.title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist + if (track.album.isNotBlank()) " · ${track.album}" else "",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Slider(
                value = scrubbing ?: if (duration > 0) {
                    (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                } else 0f,
                onValueChange = { scrubbing = it },
                onValueChangeFinished = {
                    scrubbing?.let { vm.seekTo((it * duration).toLong()) }
                    scrubbing = null
                },
            )
            Row {
                Text(formatTime(state.positionMs), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Text(formatTime(duration), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::toggleShuffle) {
                    Icon(
                        IconShuffle,
                        contentDescription = "Acak",
                        tint = if (state.shuffled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = vm::previous) {
                    Icon(
                        IconSkipPrevious,
                        contentDescription = "Sebelumnya",
                        modifier = Modifier.size(36.dp),
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp).clickable { vm.togglePlay() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (state.isPlaying) IconPause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Jeda" else "Putar",
                            tint = Color.White,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                IconButton(onClick = vm::next) {
                    Icon(
                        IconSkipNext,
                        contentDescription = "Berikutnya",
                        modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = vm::cycleRepeat) {
                    Icon(
                        if (state.repeat == "one") IconRepeatOne
                        else IconRepeat,
                        contentDescription = "Ulangi",
                        tint = if (state.repeat != "off") MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TextButton(
                    onClick = {
                        showLyrics = !showLyrics
                        if (showLyrics) showQueue = false
                    },
                ) {
                    Icon(IconLyrics, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Lirik",
                        color = if (showLyrics) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        showQueue = !showQueue
                        if (showQueue) showLyrics = false
                    },
                ) {
                    Icon(IconQueueMusic, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Antrean (${state.queue.size})",
                        color = if (showQueue) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun LyricsView(state: PlayerUiState, modifier: Modifier = Modifier) {
    if (state.lyrics.isEmpty()) {
        Box(modifier.fillMaxWidth(), Alignment.Center) {
            Text(
                "Lirik belum tersedia untuk lagu ini.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val active = state.lyrics.indexOfLast { it.timeMs <= state.positionMs }
    val listState = rememberLazyListState()
    LaunchedEffect(active) {
        if (active >= 0) listState.animateScrollToItem(active)
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState) {
        itemsIndexed(state.lyrics) { index, line ->
            Text(
                line.text,
                fontSize = if (index == active) 22.sp else 17.sp,
                fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal,
                color = if (index == active) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
fun QueueView(state: PlayerUiState, vm: PlayerViewModel, modifier: Modifier = Modifier) {
    LazyColumn(modifier.fillMaxWidth()) {
        itemsIndexed(state.queue) { index, track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(
                        track = track,
                        isCurrent = index == state.currentIndex,
                        isFavorite = track.id in state.library.favorites,
                        onClick = { vm.jumpTo(index) },
                        onFavorite = { vm.toggleFavorite(track.id) },
                    )
                }
                IconButton(onClick = { vm.removeFromQueue(index) }) {
                    Icon(Icons.Filled.Close, contentDescription = "Hapus dari antrean")
                }
            }
        }
    }
}
