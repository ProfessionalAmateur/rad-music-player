package com.radmusicplayer

/*
 * Gets the cover art of a song, and draws it.
 *
 * Android finds the picture inside the file, or beside it in the folder, and keeps a small copy.
 * The first time can be slow for a long file. After that it is quick, for other apps too.
 */

import android.content.Context
import android.graphics.Bitmap
import android.os.CancellationSignal
import android.os.OperationCanceledException
import android.util.Log
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How long to look for a cover before showing the music note in the meantime. */
private const val NOTE_AFTER_MS = 300L

/**
 * Loads the cover art to fit a square of [pixels], or returns null if the song has none.
 * Reading a file can be slow, so call this away from the thread that draws the screen.
 * [stop] tells Android to give up.
 */
fun Context.loadCover(songId: Long, pixels: Int, stop: CancellationSignal): Bitmap? = try {
    contentResolver.loadThumbnail(songAddress(songId), Size(pixels, pixels), stop)
} catch (_: IOException) {
    null // No cover art.
} catch (_: OperationCanceledException) {
    null // No longer needed.
} catch (problem: RuntimeException) {
    // Another part of Android makes the picture. Its problems must not close this app.
    Log.w("CoverArt", "Could not load the cover", problem)
    null
}

/**
 * A square with the song's cover art, or a music note if it has none. [size] is roughly how large
 * it will be, so the picture is loaded large enough.
 *
 * Going to another song stops the search for the last one. With [finishSearch] it carries on, for
 * when Android is about to need the same picture.
 */
@Composable
fun Cover(songId: Long, size: Dp, modifier: Modifier, finishSearch: Boolean = false) {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.roundToPx() * 3 / 2 }
    var cover by remember(songId) { mutableStateOf<ImageBitmap?>(null) }
    // Most covers load at once, and the note would flash before each. A long file can take seconds,
    // so then the note is shown until we know.
    var showNote by remember(songId) { mutableStateOf(false) }
    LaunchedEffect(songId) {
        val waiting = launch {
            delay(NOTE_AFTER_MS)
            showNote = true
        }
        val stop = CancellationSignal()
        // Does nothing but wait, until this is no longer needed or the search is done.
        val watching = launch {
            try {
                awaitCancellation()
            } finally {
                if (!finishSearch) stop.cancel()
            }
        }
        // Reading a file can be slow, so do it away from the thread that draws the screen.
        cover = withContext(Dispatchers.IO) {
            context.loadCover(songId, pixels, stop)?.asImageBitmap()
        }
        watching.cancel()
        waiting.cancel()
        showNote = cover == null
    }
    Box(
        modifier
            .clip(SquareShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(thinBorder(), SquareShape),
        contentAlignment = Alignment.Center,
    ) {
        // Both are only decoration, so screen readers can skip them.
        cover?.let {
            Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (showNote) {
            Icon(
                painterResource(R.drawable.ic_music_note),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.playerArrows.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxSize(0.5f),
            )
        }
    }
}
