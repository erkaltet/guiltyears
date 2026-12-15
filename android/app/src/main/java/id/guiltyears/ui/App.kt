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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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

enum class Tab(val label: String) { Home("Home"), Search("Search"), Library("Library"), Settings("Settings") }

@Composable
fun GuiltyEarsApp(vm: PlayerViewModel) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.Home) }
    var nowPlayingOpen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            snackbar.showSnackbar(state.message)
            vm.clearMessage()
        }
    }

    GuiltyEarsTheme(state.library.settings.accent) {
        if (nowPlayingOpen && state.current != null) {
            NowPlayingScreen(
                state = state,
                vm = vm,
                onClose = { nowPlayingOpen = false },
            )
            return@GuiltyEarsTheme
        }
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column {
                    if (state.current != null) {
                        MiniPlayer(
                            state = state,
                            onToggle = vm::togglePlay,
                            onNext = vm::next,
                            onOpen = { nowPlayingOpen = true },
                        )
                    }
                    NavigationBar(containerColor = InkSurface) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { tab = t },
                                icon = {
                                    Icon(
                                        when (t) {
                                            Tab.Home -> Icons.Filled.Home
                                            Tab.Search -> Icons.Filled.Search
                                            Tab.Library -> IconLibraryMusic
                                            Tab.Settings -> Icons.Filled.Settings
                                        },
                                        contentDescription = t.label,
                                    )
                                },
                                label = { Text(t.label) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(padding),
            ) {
                when (tab) {
                    Tab.Home -> HomeScreen(state, vm)
                    Tab.Search -> SearchScreen(state, vm)
                    Tab.Library -> LibraryScreen(state, vm)
                    Tab.Settings -> SettingsScreen(state, vm)
                }
            }
        }
    }
}

@Composable
fun Artwork(track: Track, size: Int, corner: Int = 4) {
    // Flat muted tile, like a placeholder cover in a real library.
    val seed = track.title.hashCode()
    val colors = listOf(
        Color(0xFF5B3A4A), Color(0xFF3A4A5B), Color(0xFF3F5548),
        Color(0xFF5B4A3A), Color(0xFF4A3A5B), Color(0xFF555555),
    )
    val c1 = colors[kotlin.math.abs(seed) % colors.size]
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(corner.dp))
            .background(c1),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            track.title.take(1).uppercase(),
            color = Color.White.copy(alpha = 0.9f),
            fontSize = (size / 2.4).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onFavorite: () -> Unit,
    onAddToPlaylist: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(track, 48)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist + if (track.sample) " · sample" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onAddToPlaylist != null) {
            IconButton(onClick = onAddToPlaylist) {
                Icon(IconPlaylistAdd, contentDescription = "Tambah ke playlist")
            }
        }
        IconButton(onClick = onFavorite) {
            Icon(
                if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = "Favorit",
                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
fun HomeScreen(state: PlayerUiState, vm: PlayerViewModel) {
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "GuiltyEars",
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    "Rust core ${state.coreVersion} · katalog sample, search live di Settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { SectionTitle("Dengarkan lagi") }
        item {
            val recent = state.library.history.mapNotNull { SampleCatalog.byId(it) }
                .ifEmpty { SampleCatalog.tracks.take(4) }
            LazyRow(
                Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(recent) { track ->
                    Column(
                        Modifier
                            .width(140.dp)
                            .clickable {
                                vm.playTracks(
                                    SampleCatalog.tracks,
                                    SampleCatalog.tracks.indexOf(track),
                                )
                            },
                    ) {
                        Artwork(track, 140, corner = 6)
                        Spacer(Modifier.height(6.dp))
                        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item { SectionTitle("Sample untukmu") }
        itemsIndexed(SampleCatalog.tracks) { index, track ->
            TrackRow(
                track = track,
                isCurrent = state.current?.id == track.id,
                isFavorite = track.id in state.library.favorites,
                onClick = { vm.playTracks(SampleCatalog.tracks, index) },
                onFavorite = { vm.toggleFavorite(track.id) },
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
