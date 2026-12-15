package id.guiltyears.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.guiltyears.PlayerUiState
import id.guiltyears.PlayerViewModel
import id.guiltyears.SampleCatalog
import id.guiltyears.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URL

enum class Tab(val label: String) { Home("Home"), Search("Search"), Library("Library"), Settings("Settings") }

@Composable
fun GuiltyEarsApp(vm: PlayerViewModel) {
    val state by vm.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.Home) }
    var nowPlayingOpen by remember { mutableStateOf(false) }
    var splashDone by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            snackbar.showSnackbar(state.message)
            vm.clearMessage()
        }
    }

    GuiltyEarsTheme(state.library.settings.accent) {
        Box(Modifier.fillMaxSize()) {
        if (nowPlayingOpen && state.current != null) {
            NowPlayingScreen(state = state, vm = vm, onClose = { nowPlayingOpen = false })
            return@GuiltyEarsTheme
        }
        Scaffold(
            containerColor = InkBlack,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column(Modifier.background(Color.Transparent)) {
                    if (state.current != null) {
                        MiniPlayer(
                            state = state,
                            onToggle = vm::togglePlay,
                            onNext = vm::next,
                            onOpen = { nowPlayingOpen = true },
                        )
                    }
                    NavigationBar(
                        containerColor = InkBlack.copy(alpha = 0.92f),
                        tonalElevation = 0.dp,
                    ) {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { tab = t },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                    indicatorColor = Color.Transparent,
                                ),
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
                                label = { Text(t.label, fontSize = 11.sp) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .background(InkBlack)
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
        if (!splashDone) {
            SplashOverlay(onDone = { splashDone = true })
        }
        }
    }
}

/** Real artwork when a URL exists; otherwise a designed flat cover:
 *  deep muted field, one soft disc, initial set large. */
@Composable
fun Artwork(track: Track, size: Int, corner: Int = 10, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, track.artworkUrl) {
        val url = track.artworkUrl
        value = if (url.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                URL(url).openStream().use { BitmapFactory.decodeStream(it) }
                    ?.asImageBitmap()
            }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(corner.dp)
    Box(
        modifier
            .size(size.dp)
            .shadow(if (size >= 120) 18.dp else 0.dp, shape, clip = false)
            .clip(shape)
            .background(artworkColor(track)),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val disc = artworkColorSecondary(track)
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    color = disc.copy(alpha = 0.55f),
                    radius = this.size.minDimension * 0.42f,
                    center = Offset(this.size.width * 0.78f, this.size.height * 0.22f),
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.18f),
                    radius = this.size.minDimension * 0.30f,
                    center = Offset(this.size.width * 0.16f, this.size.height * 0.88f),
                )
            }
            Text(
                track.title.take(1).uppercase(),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = (size / 2.6).sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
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
    showDivider: Boolean = true,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 20.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(track, 54, corner = 9)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    track.artist + if (track.sample) " · sample" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (onAddToPlaylist != null) {
                IconButton(onClick = onAddToPlaylist) {
                    Icon(IconPlaylistAdd, contentDescription = "Tambah ke playlist", tint = TextSecondary)
                }
            }
            IconButton(onClick = onFavorite) {
                Icon(
                    if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    contentDescription = "Favorit",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else TextSecondary,
                    modifier = Modifier.size(21.dp),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                Modifier.padding(start = 87.dp, end = 20.dp),
                thickness = 0.5.dp,
                color = Hairline,
            )
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 26.dp, bottom = 12.dp),
    )
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null) {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge)
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
    }
}

@Composable
fun HomeScreen(state: PlayerUiState, vm: PlayerViewModel) {
    val recent = state.library.history.mapNotNull { vm.trackById(it) }
        .ifEmpty { SampleCatalog.tracks.take(4) }
    val featured = state.current ?: recent.firstOrNull() ?: SampleCatalog.tracks.first()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                if (state.library.settings.artworkTheme) {
                                    artworkColor(featured).copy(alpha = 0.55f)
                                } else InkBlack,
                                InkBlack,
                            ),
                        ),
                    ),
            ) {
                Column {
                    ScreenHeader(
                        "GuiltyEars",
                        "Rust core ${state.coreVersion} · katalog sample, search live di Settings",
                    )
                    SectionTitle("Dengarkan lagi")
                    LazyRow(
                        Modifier.padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(recent) { track ->
                            Column(
                                Modifier
                                    .width(168.dp)
                                    .clickable {
                                        val list = SampleCatalog.tracks
                                        val idx = list.indexOfFirst { it.id == track.id }
                                        if (idx >= 0) vm.playTracks(list, idx)
                                        else vm.playTracks(recent, recent.indexOf(track))
                                    },
                            ) {
                                Artwork(track, 168, corner = 14)
                                Spacer(Modifier.height(9.dp))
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
                        }
                    }
                    Spacer(Modifier.height(8.dp))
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
                showDivider = index != SampleCatalog.tracks.lastIndex,
            )
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}
