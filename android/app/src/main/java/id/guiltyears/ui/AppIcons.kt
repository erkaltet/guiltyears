package id.guiltyears.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Authored 24dp filled icons, same grid/weight as Material icons. */
private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f,
    ).apply(block).build()

val IconPause: ImageVector = icon("Pause") {
    path { moveTo(6f, 5f); lineTo(10f, 5f); lineTo(10f, 19f); lineTo(6f, 19f); close() }
    path { moveTo(14f, 5f); lineTo(18f, 5f); lineTo(18f, 19f); lineTo(14f, 19f); close() }
}

val IconSkipNext: ImageVector = icon("SkipNext") {
    path { moveTo(6f, 6f); lineTo(16f, 12f); lineTo(6f, 18f); close() }
    path { moveTo(17f, 6f); lineTo(19f, 6f); lineTo(19f, 18f); lineTo(17f, 18f); close() }
}

val IconSkipPrevious: ImageVector = icon("SkipPrevious") {
    path { moveTo(18f, 6f); lineTo(8f, 12f); lineTo(18f, 18f); close() }
    path { moveTo(5f, 6f); lineTo(7f, 6f); lineTo(7f, 18f); lineTo(5f, 18f); close() }
}

val IconShuffle: ImageVector = icon("Shuffle") {
    path {
        moveTo(3f, 7f); lineTo(7f, 7f); curveTo(10f, 7f, 11f, 10f, 13f, 12f)
        curveTo(15f, 14f, 16f, 17f, 19f, 17f); lineTo(21f, 17f); lineTo(21f, 19f)
        lineTo(19f, 19f); curveTo(15f, 19f, 13.5f, 15.5f, 12f, 13.5f)
        curveTo(10.5f, 15.5f, 9f, 19f, 5f, 19f); lineTo(3f, 19f); lineTo(3f, 17f)
        lineTo(5f, 17f); curveTo(8f, 17f, 9f, 14f, 10.6f, 12f)
        curveTo(9f, 10f, 8f, 9f, 5f, 9f); lineTo(3f, 9f); close()
    }
    path { moveTo(17f, 5f); lineTo(21f, 7f); lineTo(17f, 9f); close() }
}

val IconRepeat: ImageVector = icon("Repeat") {
    path {
        moveTo(7f, 7f); lineTo(14f, 7f); lineTo(14f, 4f); lineTo(19f, 8f)
        lineTo(14f, 12f); lineTo(14f, 9f); lineTo(7f, 9f); lineTo(7f, 15f)
        lineTo(5f, 15f); lineTo(5f, 7f); close()
    }
    path {
        moveTo(17f, 17f); lineTo(10f, 17f); lineTo(10f, 20f); lineTo(5f, 16f)
        lineTo(10f, 12f); lineTo(10f, 15f); lineTo(17f, 15f); lineTo(17f, 9f)
        lineTo(19f, 9f); lineTo(19f, 17f); close()
    }
}

val IconRepeatOne: ImageVector = icon("RepeatOne") {
    path {
        moveTo(7f, 7f); lineTo(14f, 7f); lineTo(14f, 4f); lineTo(19f, 8f)
        lineTo(14f, 12f); lineTo(14f, 9f); lineTo(7f, 9f); lineTo(7f, 15f)
        lineTo(5f, 15f); lineTo(5f, 7f); close()
    }
    path {
        moveTo(17f, 17f); lineTo(13f, 17f); lineTo(13f, 15f); lineTo(17f, 15f)
        lineTo(17f, 9f); lineTo(19f, 9f); lineTo(19f, 17f); close()
    }
    path { moveTo(11f, 10f); lineTo(13f, 10f); lineTo(13f, 16f); lineTo(11f, 16f); close() }
}

val IconLibraryMusic: ImageVector = icon("LibraryMusic") {
    path { moveTo(4f, 4f); lineTo(6f, 4f); lineTo(6f, 20f); lineTo(4f, 20f); close() }
    path { moveTo(8f, 6f); lineTo(10f, 6f); lineTo(10f, 18f); lineTo(8f, 18f); close() }
    path {
        moveTo(14f, 6f); lineTo(20f, 4.5f); lineTo(20f, 15f)
        curveTo(20f, 16.7f, 18.7f, 18f, 17f, 18f)
        curveTo(15.3f, 18f, 14f, 16.7f, 14f, 15f); close()
    }
}

val IconPlaylistAdd: ImageVector = icon("PlaylistAdd") {
    path { moveTo(3f, 6f); lineTo(13f, 6f); lineTo(13f, 8f); lineTo(3f, 8f); close() }
    path { moveTo(3f, 10f); lineTo(13f, 10f); lineTo(13f, 12f); lineTo(3f, 12f); close() }
    path { moveTo(3f, 14f); lineTo(9f, 14f); lineTo(9f, 16f); lineTo(3f, 16f); close() }
    path { moveTo(16f, 13f); lineTo(18f, 13f); lineTo(18f, 16f); lineTo(21f, 16f); lineTo(21f, 18f); lineTo(18f, 18f); lineTo(18f, 21f); lineTo(16f, 21f); lineTo(16f, 18f); lineTo(13f, 18f); lineTo(13f, 16f); lineTo(16f, 16f); close() }
}

val IconQueueMusic: ImageVector = icon("QueueMusic") {
    path { moveTo(3f, 6f); lineTo(15f, 6f); lineTo(15f, 8f); lineTo(3f, 8f); close() }
    path { moveTo(3f, 10f); lineTo(15f, 10f); lineTo(15f, 12f); lineTo(3f, 12f); close() }
    path { moveTo(3f, 14f); lineTo(11f, 14f); lineTo(11f, 16f); lineTo(3f, 16f); close() }
    path { moveTo(15f, 13f); lineTo(21f, 17f); lineTo(15f, 21f); close() }
}

val IconLyrics: ImageVector = icon("Lyrics") {
    path { moveTo(4f, 5f); lineTo(13f, 5f); lineTo(13f, 7f); lineTo(4f, 7f); close() }
    path { moveTo(4f, 9f); lineTo(13f, 9f); lineTo(13f, 11f); lineTo(4f, 11f); close() }
    path { moveTo(4f, 13f); lineTo(10f, 13f); lineTo(10f, 15f); lineTo(4f, 15f); close() }
    path {
        moveTo(15f, 8f); lineTo(20f, 6.8f); lineTo(20f, 16f)
        curveTo(20f, 17.7f, 18.7f, 19f, 17f, 19f)
        curveTo(15.3f, 19f, 14f, 17.7f, 14f, 16f)
        curveTo(14f, 14.3f, 15.3f, 13f, 17f, 13f)
        lineTo(18f, 13f); lineTo(18f, 9.4f); lineTo(15f, 10.1f); close()
    }
}

val IconDownload: ImageVector = icon("Download") {
    path {
        moveTo(11f, 3f); lineTo(13f, 3f); lineTo(13f, 13.2f)
        lineTo(16.6f, 9.6f); lineTo(18f, 11f); lineTo(12f, 17f)
        lineTo(6f, 11f); lineTo(7.4f, 9.6f); lineTo(11f, 13.2f); close()
    }
    path { moveTo(5f, 19f); lineTo(19f, 19f); lineTo(19f, 21f); lineTo(5f, 21f); close() }
}
