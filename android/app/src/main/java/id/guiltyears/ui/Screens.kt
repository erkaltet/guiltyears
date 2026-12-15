package id.guiltyears.ui

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.guiltyears.PlayerUiState
import id.guiltyears.PlayerViewModel
import id.guiltyears.SampleCatalog
import id.guiltyears.Track
import kotlin.math.cos
import kotlin.math.sin

@Composable
private fun GlassField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    onSearch: (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = TextSecondary) },
        label = label?.let { { Text(it) } },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (password) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (onSearch != null) ImeAction.Search else ImeAction.Default,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = GlassSurface,
            unfocusedContainerColor = GlassSurface,
            focusedBorderColor = Color.White.copy(alpha = 0.25f),
            unfocusedBorderColor = Color.Transparent,
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            cursorColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = modifier,
    )
}

@Composable
fun SearchScreen(state: PlayerUiState, vm: PlayerViewModel) {
    var query by remember { mutableStateOf("") }
    var addTarget by remember { mutableStateOf<Track?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Search")
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                GlassField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "Lagu, album, artis…",
                    modifier = Modifier.fillMaxWidth(),
                    onSearch = { vm.search(query) },
                )
                Icon(
                    Icons.Filled.Search,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp).size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Button(
                onClick = { vm.search(query) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) { Text("Cari", fontWeight = FontWeight.Bold) }
        }
        if (state.searching || state.resolving) {
            Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }
        if (state.search.message.isNotBlank()) {
            Text(
                state.search.message,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (state.search.artists.isNotEmpty()) {
                item { SectionTitle("Artis") }
                item {
                    LazyRow(
                        Modifier.padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                    ) {
                        items(state.search.artists) { artist ->
                            Column(
                                Modifier.width(84.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    Modifier
                                        .size(76.dp)
                                        .clip(CircleShape)
                                        .background(InkCard),
                                    Alignment.Center,
                                ) {
                                    Text(
                                        artist.take(1).uppercase(),
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White.copy(alpha = 0.9f),
                                    )
                                }
                                Spacer(Modifier.height(7.dp))
                                Text(
                                    artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            if (state.search.albums.isNotEmpty()) {
                item { SectionTitle("Album") }
                items(state.search.albums) { album ->
                    Text(
                        album,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 7.dp),
                    )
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
            item { Spacer(Modifier.height(28.dp)) }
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
        containerColor = InkSurface,
        title = { Text("Tambah ke playlist") },
        text = {
            Column {
                state.library.playlists.forEach { playlist ->
                    TextButton(
                        onClick = {
                            vm.addToPlaylist(playlist.name, track.id)
                            onDismiss()
                        },
                    ) { Text(playlist.name, color = Color.White) }
                }
                GlassField(
                    value = newName,
                    onValueChange = { newName = it },
                    placeholder = "Playlist baru",
                    modifier = Modifier.fillMaxWidth(),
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
private fun EmptyNote(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 20.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = TextSecondary,
    )
}

@Composable
fun LibraryScreen(state: PlayerUiState, vm: PlayerViewModel) {
    var newPlaylist by remember { mutableStateOf("") }
    var openPlaylist by remember { mutableStateOf<String?>(null) }
    val favorites = state.library.favorites.mapNotNull { vm.trackById(it) }
    val history = state.library.history.mapNotNull { vm.trackById(it) }
    val downloads = state.library.downloads
    val local = state.library.localTracks
    val importer = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> vm.importLocalFiles(uris) }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenHeader("Library") }
        item { SectionTitle("Playlist") }
        item {
            Row(
                Modifier.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassField(
                    value = newPlaylist,
                    onValueChange = { newPlaylist = it },
                    placeholder = "Nama playlist baru",
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Button(
                    onClick = {
                        vm.createPlaylist(newPlaylist.trim())
                        newPlaylist = ""
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Buat", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (state.library.playlists.isEmpty()) {
            item { EmptyNote("Belum ada playlist. Buat satu di atas.") }
        }
        items(state.library.playlists) { playlist ->
            val tracks = playlist.trackIds.mapNotNull { vm.trackById(it) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(InkSurface)
                    .border(0.5.dp, Hairline, RoundedCornerShape(16.dp)),
            ) {
                Row(
                    Modifier
                        .clickable {
                            openPlaylist = if (openPlaylist == playlist.name) null else playlist.name
                        }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tracks.isNotEmpty()) {
                        Artwork(tracks.first(), 52, corner = 9)
                        Spacer(Modifier.width(13.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${tracks.size} lagu",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    if (tracks.isNotEmpty()) {
                        IconButton(onClick = { vm.playTracks(tracks, 0) }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = "Putar playlist")
                        }
                    }
                    IconButton(onClick = { vm.deletePlaylist(playlist.name) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Hapus playlist", tint = TextSecondary)
                    }
                }
                if (openPlaylist == playlist.name) {
                    tracks.forEachIndexed { index, track ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                            ) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Keluarkan",
                                    tint = TextSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { SectionTitle("Unduhan") }
        if (downloads.isEmpty()) {
            item { EmptyNote("Belum ada unduhan. Ketuk ikon unduh di Now Playing.") }
        }
        itemsIndexed(downloads) { index, track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(
                        track = track,
                        isCurrent = state.current?.id == track.id,
                        isFavorite = track.id in state.library.favorites,
                        onClick = { vm.playTracks(downloads, index) },
                        onFavorite = { vm.toggleFavorite(track.id) },
                    )
                }
                IconButton(onClick = { vm.deleteDownload(track.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Hapus unduhan", tint = TextSecondary)
                }
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) { SectionTitle("File lokal") }
                TextButton(onClick = { importer.launch(arrayOf("audio/*")) }) {
                    Text("Impor", fontWeight = FontWeight.Bold)
                }
            }
        }
        if (local.isEmpty()) {
            item { EmptyNote("Belum ada file lokal. Impor dari penyimpanan HP.") }
        }
        itemsIndexed(local) { index, track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TrackRow(
                        track = track,
                        isCurrent = state.current?.id == track.id,
                        isFavorite = track.id in state.library.favorites,
                        onClick = { vm.playTracks(local, index) },
                        onFavorite = { vm.toggleFavorite(track.id) },
                    )
                }
                IconButton(onClick = { vm.deleteLocalTrack(track.id) }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Hapus file lokal", tint = TextSecondary)
                }
            }
        }

        item { SectionTitle("Favorit") }
        if (favorites.isEmpty()) {
            item { EmptyNote("Belum ada favorit. Ketuk ikon hati di lagu mana pun.") }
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
            item { EmptyNote("Belum ada riwayat putar.") }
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
        item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    SectionTitle(title)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(InkSurface)
            .border(0.5.dp, Hairline, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun SettingLabel(text: String, note: String? = null) {
    Text(text, style = MaterialTheme.typography.titleSmall)
    if (note != null) {
        Spacer(Modifier.height(3.dp))
        Text(note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

@Composable
private fun ToggleRow(label: String, note: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { SettingLabel(label, note) }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                checkedThumbColor = Color.White,
            ),
        )
    }
}

@Composable
fun SettingsScreen(state: PlayerUiState, vm: PlayerViewModel) {
    val settings = state.library.settings
    var endpoint by remember(settings.searchEndpoint) { mutableStateOf(settings.searchEndpoint) }
    var apiKey by remember(settings.searchApiKey) { mutableStateOf(settings.searchApiKey) }
    var proxyHost by remember(settings.proxyHost) { mutableStateOf(settings.proxyHost) }
    var proxyPort by remember(settings.proxyPort) { mutableStateOf(settings.proxyPort) }
    var lbToken by remember(settings.listenBrainzToken) { mutableStateOf(settings.listenBrainzToken) }
    var lfKey by remember(settings.lastFmApiKey) { mutableStateOf(settings.lastFmApiKey) }
    var lfSecret by remember(settings.lastFmSecret) { mutableStateOf(settings.lastFmSecret) }
    var lfSession by remember(settings.lastFmSession) { mutableStateOf(settings.lastFmSession) }
    var google by remember(settings.googleAccount) { mutableStateOf(settings.googleAccount) }
    var spotify by remember(settings.spotifyAccount) { mutableStateOf(settings.spotifyAccount) }
    var discord by remember(settings.discordAccount) { mutableStateOf(settings.discordAccount) }
    var lossless by remember(settings.losslessSource) { mutableStateOf(settings.losslessSource) }

    LazyColumn(Modifier.fillMaxSize()) {
        item { ScreenHeader("Settings") }

        item {
            SettingsGroup("Kualitas") {
                SettingLabel("Wi-Fi")
                ChoiceRow(listOf("Rendah", "Sedang", "Tinggi", "Lossless"), settings.wifiQuality) {
                    vm.updateSettings(settings.copy(wifiQuality = it))
                }
                Spacer(Modifier.height(14.dp))
                SettingLabel("Data seluler")
                ChoiceRow(listOf("Rendah", "Sedang", "Tinggi"), settings.mobileQuality) {
                    vm.updateSettings(settings.copy(mobileQuality = it))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Dipakai memilih bitrate stream saat search live.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                )
            }
        }

        item {
            SettingsGroup("Playback") {
                SettingLabel("Crossfade: ${settings.crossfadeSec} detik")
                Slider(
                    value = settings.crossfadeSec.toFloat(),
                    onValueChange = { vm.updateSettings(settings.copy(crossfadeSec = it.toInt())) },
                    valueRange = 0f..12f,
                    steps = 11,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                    ),
                )
                Spacer(Modifier.height(6.dp))
                ToggleRow(
                    "Skip silence",
                    "Lewati bagian senyap panjang (Media3).",
                    settings.skipSilence,
                ) { vm.updateSettings(settings.copy(skipSilence = it)) }
                Spacer(Modifier.height(12.dp))
                SettingLabel("Kecepatan putar")
                ChoiceRow(
                    listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x"),
                    "${settings.playbackSpeed}x".replace(".0x", "x"),
                ) { vm.setSpeed(it.removeSuffix("x").toFloat()) }
            }
        }

        item {
            SettingsGroup("Tampilan") {
                ToggleRow(
                    "Tema mengikuti artwork",
                    "Warna latar mengikuti sampul lagu.",
                    settings.artworkTheme,
                ) { vm.updateSettings(settings.copy(artworkTheme = it)) }
                Spacer(Modifier.height(12.dp))
                ToggleRow(
                    "Canvas animasi",
                    "Latar bergerak pelan di Now Playing. Matikan untuk hemat baterai.",
                    settings.animatedCanvas,
                ) { vm.updateSettings(settings.copy(animatedCanvas = it)) }
                Spacer(Modifier.height(14.dp))
                SettingLabel("Warna aksen")
                ChoiceRow(listOf("Magenta", "Violet", "Amber"), settings.accent) {
                    vm.updateSettings(settings.copy(accent = it))
                }
            }
        }

        item {
            SettingsGroup("Search live") {
                Text(
                    "Endpoint InnerTube dan API key milikmu. Tanpa ini, Search memakai katalog sample.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                GlassField(endpoint, { endpoint = it }, "https://…/youtubei/v1",
                    Modifier.fillMaxWidth(), label = "Endpoint")
                Spacer(Modifier.height(10.dp))
                GlassField(apiKey, { apiKey = it }, "API key",
                    Modifier.fillMaxWidth(), label = "API key", password = true)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        vm.updateSettings(
                            settings.copy(
                                searchEndpoint = endpoint.trim(),
                                searchApiKey = apiKey.trim(),
                            ),
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Simpan konfigurasi search", fontWeight = FontWeight.Bold) }
            }
        }

        item {
            SettingsGroup("Proxy") {
                Text(
                    "Untuk permintaan aplikasi (search, lirik, unduhan, scrobble). " +
                        "Stream playback mengikuti jaringan sistem.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                ChoiceRow(listOf("Off", "HTTP", "SOCKS5"), settings.proxyType) {
                    vm.updateSettings(settings.copy(proxyType = it))
                }
                Spacer(Modifier.height(12.dp))
                Row {
                    GlassField(proxyHost, { proxyHost = it }, "host",
                        Modifier.weight(1f), label = "Host")
                    Spacer(Modifier.width(10.dp))
                    GlassField(proxyPort, { proxyPort = it }, "8080",
                        Modifier.width(110.dp), label = "Port",
                        keyboardType = KeyboardType.Number)
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        vm.updateSettings(
                            settings.copy(proxyHost = proxyHost.trim(), proxyPort = proxyPort.trim()),
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Simpan proxy", fontWeight = FontWeight.Bold) }
            }
        }

        item {
            SettingsGroup("Scrobble") {
                SettingLabel("ListenBrainz", "Token pengguna dari listenbrainz.org.")
                Spacer(Modifier.height(10.dp))
                GlassField(lbToken, { lbToken = it }, "Token",
                    Modifier.fillMaxWidth(), password = true)
                Spacer(Modifier.height(16.dp))
                SettingLabel("Last.fm", "API key, secret, dan session key milikmu.")
                Spacer(Modifier.height(10.dp))
                GlassField(lfKey, { lfKey = it }, "API key", Modifier.fillMaxWidth(), password = true)
                Spacer(Modifier.height(10.dp))
                GlassField(lfSecret, { lfSecret = it }, "Secret", Modifier.fillMaxWidth(), password = true)
                Spacer(Modifier.height(10.dp))
                GlassField(lfSession, { lfSession = it }, "Session key", Modifier.fillMaxWidth(), password = true)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        vm.updateSettings(
                            settings.copy(
                                listenBrainzToken = lbToken.trim(),
                                lastFmApiKey = lfKey.trim(),
                                lastFmSecret = lfSecret.trim(),
                                lastFmSession = lfSession.trim(),
                            ),
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Simpan scrobble", fontWeight = FontWeight.Bold) }
            }
        }

        item {
            SettingsGroup("Akun & sumber lain") {
                Text(
                    "Belum tersambung. Isi akunmu di sini sebagai penanda; " +
                        "login resmi menyusul dan belum berpura-pura jalan.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                )
                Spacer(Modifier.height(12.dp))
                GlassField(google, { google = it }, "Akun Google", Modifier.fillMaxWidth(), label = "Google sign-in (stub)")
                Spacer(Modifier.height(10.dp))
                GlassField(spotify, { spotify = it }, "Akun Spotify", Modifier.fillMaxWidth(), label = "Spotify import (stub)")
                Spacer(Modifier.height(10.dp))
                GlassField(discord, { discord = it }, "Akun Discord", Modifier.fillMaxWidth(), label = "Discord presence (stub)")
                Spacer(Modifier.height(10.dp))
                GlassField(lossless, { lossless = it }, "Sumber lossless", Modifier.fillMaxWidth(), label = "Lossless source (stub)")
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        vm.updateSettings(
                            settings.copy(
                                googleAccount = google.trim(),
                                spotifyAccount = spotify.trim(),
                                discordAccount = discord.trim(),
                                losslessSource = lossless.trim(),
                            ),
                        )
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text("Simpan", fontWeight = FontWeight.Bold) }
            }
        }

        item {
            Spacer(Modifier.height(26.dp))
            Text(
                "GuiltyEars · Rust core ${state.coreVersion}",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(28.dp))
        }
    }
}

@Composable
fun ChoiceRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        Modifier.padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(options) { option ->
            val isSelected = option == selected
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else Color.White.copy(alpha = 0.08f),
                modifier = Modifier.clickable { onSelect(option) },
            ) {
                Text(
                    option,
                    Modifier.padding(horizontal = 15.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) Color.White else Color.White.copy(alpha = 0.85f),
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
    val fraction = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(16.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF2A2A2E).copy(alpha = 0.92f))
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
            .clickable { onOpen() },
    ) {
        Column {
            Row(
                Modifier.padding(start = 10.dp, end = 6.dp, top = 9.dp, bottom = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(track, 46, corner = 9)
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggle) {
                    Icon(
                        if (state.isPlaying) IconPause else Icons.Filled.PlayArrow,
                        contentDescription = if (state.isPlaying) "Jeda" else "Putar",
                        modifier = Modifier.size(30.dp),
                    )
                }
                IconButton(onClick = onNext) {
                    Icon(IconSkipNext, contentDescription = "Berikutnya", modifier = Modifier.size(28.dp))
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(Color.White.copy(alpha = 0.14f)),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(fraction)
                        .height(2.5.dp)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

@Composable
private fun ArtworkCanvas(track: Track, animated: Boolean) {
    val base = artworkColor(track)
    val second = artworkColorSecondary(track)
    val transition = rememberInfiniteTransition(label = "canvas")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(28_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )
    val p = if (animated) phase else 0.8f
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.verticalGradient(
                listOf(base.copy(alpha = 0.85f), InkBlack),
                endY = size.height * 0.85f,
            ),
        )
        drawCircle(
            color = second.copy(alpha = 0.38f),
            radius = size.minDimension * 0.62f,
            center = Offset(
                size.width * (0.78f + 0.10f * cos(p.toDouble()).toFloat()),
                size.height * (0.16f + 0.06f * sin(p.toDouble()).toFloat()),
            ),
        )
        drawCircle(
            color = base.copy(alpha = 0.45f),
            radius = size.minDimension * 0.48f,
            center = Offset(
                size.width * (0.12f + 0.08f * sin(p.toDouble() * 0.7).toFloat()),
                size.height * (0.52f + 0.05f * cos(p.toDouble() * 0.7).toFloat()),
            ),
        )
        drawRect(Color.Black.copy(alpha = 0.22f))
    }
}

@Composable
fun NowPlayingScreen(state: PlayerUiState, vm: PlayerViewModel, onClose: () -> Unit) {
    val track = state.current ?: return
    val context = LocalContext.current
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showExtras by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }
    val duration = state.durationMs.takeIf { it > 0 } ?: track.durationMs
    val settings = state.library.settings
    val artworkScale by animateFloatAsState(
        targetValue = if (state.isPlaying) 1f else 0.92f,
        animationSpec = tween(450),
        label = "artworkScale",
    )
    val downloaded = state.library.downloads.any { it.id == track.id }

    Box(Modifier.fillMaxSize().background(InkBlack)) {
        if (settings.artworkTheme) {
            ArtworkCanvas(track, settings.animatedCanvas)
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Tutup", modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.weight(1f))
                Text(
                    track.album.ifBlank { "Now Playing" },
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { vm.toggleFavorite(track.id) }) {
                    Icon(
                        if (track.id in state.library.favorites) Icons.Filled.Favorite
                        else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorit",
                        tint = if (track.id in state.library.favorites) {
                            MaterialTheme.colorScheme.primary
                        } else Color.White.copy(alpha = 0.75f),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            if (showLyrics) {
                LyricsView(state, Modifier.weight(1f))
            } else if (showQueue) {
                QueueView(state, vm, Modifier.weight(1f))
            } else {
                Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                    Artwork(
                        track, 330, corner = 16,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .aspectRatio(1f)
                            .scale(artworkScale),
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                track.title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                track.artist,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = TextSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(14.dp))
            Slider(
                value = scrubbing ?: if (duration > 0) {
                    (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
                } else 0f,
                onValueChange = { scrubbing = it },
                onValueChangeFinished = {
                    scrubbing?.let { vm.seekTo((it * duration).toLong()) }
                    scrubbing = null
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White.copy(alpha = 0.9f),
                    inactiveTrackColor = Color.White.copy(alpha = 0.22f),
                ),
            )
            Row {
                Text(formatTime(state.positionMs), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(
                    "-" + formatTime((duration - state.positionMs).coerceAtLeast(0)),
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary,
                )
            }
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::previous, modifier = Modifier.size(64.dp)) {
                    Icon(IconSkipPrevious, contentDescription = "Sebelumnya", modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.width(18.dp))
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier
                        .size(76.dp)
                        .shadow(18.dp, CircleShape)
                        .clickable { vm.togglePlay() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (state.isPlaying) IconPause else Icons.Filled.PlayArrow,
                            contentDescription = if (state.isPlaying) "Jeda" else "Putar",
                            tint = Color.Black,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                Spacer(Modifier.width(18.dp))
                IconButton(onClick = vm::next, modifier = Modifier.size(64.dp)) {
                    Icon(IconSkipNext, contentDescription = "Berikutnya", modifier = Modifier.size(42.dp))
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = vm::toggleShuffle) {
                    Icon(
                        IconShuffle,
                        contentDescription = "Acak",
                        tint = if (state.shuffled) MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.65f),
                    )
                }
                IconButton(onClick = {
                    showLyrics = !showLyrics
                    if (showLyrics) showQueue = false
                }) {
                    Icon(
                        IconLyrics,
                        contentDescription = "Lirik",
                        tint = if (showLyrics) MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.65f),
                    )
                }
                IconButton(onClick = {
                    showQueue = !showQueue
                    if (showQueue) showLyrics = false
                }) {
                    Icon(
                        IconQueueMusic,
                        contentDescription = "Antrean",
                        tint = if (showQueue) MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.65f),
                    )
                }
                IconButton(
                    onClick = { if (downloaded) vm.deleteDownload(track.id) else vm.downloadTrack(track) },
                ) {
                    if (track.id in state.downloading) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            IconDownload,
                            contentDescription = if (downloaded) "Hapus unduhan" else "Unduh",
                            tint = if (downloaded) MaterialTheme.colorScheme.primary
                            else Color.White.copy(alpha = 0.65f),
                        )
                    }
                }
                IconButton(onClick = vm::cycleRepeat) {
                    Icon(
                        if (state.repeat == "one") IconRepeatOne else IconRepeat,
                        contentDescription = "Ulangi",
                        tint = if (state.repeat != "off") MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.65f),
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                TextButton(onClick = { showExtras = !showExtras }) {
                    Text(
                        if (showExtras) "Tutup" else "Lainnya",
                        color = TextSecondary,
                    )
                }
            }
            if (showExtras) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(0.5.dp, Hairline, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    SettingLabel("Kecepatan")
                    ChoiceRow(
                        listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x"),
                        "${settings.playbackSpeed}x".replace(".0x", "x"),
                    ) { vm.setSpeed(it.removeSuffix("x").toFloat()) }
                    Spacer(Modifier.height(14.dp))
                    SettingLabel("Sleep timer")
                    ChoiceRow(
                        listOf("Off", "15", "30", "60"),
                        if (state.sleepTimerMin == 0) "Off" else state.sleepTimerMin.toString(),
                    ) { vm.setSleepTimer(if (it == "Off") 0 else it.toInt()) }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                                    .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                runCatching { context.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(12.dp),
                        ) { Text("EQ sistem") }
                    }
                    Spacer(Modifier.height(14.dp))
                    HorizontalDivider(color = Hairline)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Statistik · buffer ${formatTime(state.bufferedMs)} · " +
                            "durasi ${formatTime(duration)} · kecepatan ${settings.playbackSpeed}x · " +
                            "kualitas Wi-Fi ${settings.wifiQuality} / seluler ${settings.mobileQuality} · " +
                            if (track.streamUrl.startsWith("/")) "file lokal/offline" else "stream",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                Spacer(Modifier.height(10.dp))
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
                color = TextSecondary,
                style = MaterialTheme.typography.titleMedium,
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
                fontSize = if (index == active) 25.sp else 19.sp,
                lineHeight = if (index == active) 32.sp else 26.sp,
                fontWeight = if (index == active) FontWeight.ExtraBold else FontWeight.Bold,
                color = if (index == active) Color.White
                else Color.White.copy(alpha = 0.38f),
                modifier = Modifier.padding(vertical = 9.dp),
            )
        }
    }
}

@Composable
fun QueueView(state: PlayerUiState, vm: PlayerViewModel, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.30f)),
    ) {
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
                    Icon(Icons.Filled.Close, contentDescription = "Hapus dari antrean", tint = TextSecondary)
                }
            }
        }
    }
}
