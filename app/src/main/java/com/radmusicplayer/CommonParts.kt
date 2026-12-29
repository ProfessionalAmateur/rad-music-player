package com.radmusicplayer

/*
 * Small pieces that several screens share.
 */

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Nearly square corners, for the driving screen's buttons and cover art. */
val SquareShape = RoundedCornerShape(2.dp)
val ThinBorderWidth = 1.dp

/** The thin line around those buttons and the cover. */
@Composable
fun thinBorder() = BorderStroke(ThinBorderWidth, MaterialTheme.colorScheme.outlineVariant)

@Composable
fun CancelButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(stringResource(R.string.cancel)) }
}

/** A red button, for something that cannot be undone. */
@Composable
fun DeleteButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(label)) }
}

/**
 * Lets a window about a song stay open when the phone is rotated. Android can only keep simple
 * values, so this takes the song apart and puts it back together. No song becomes an empty list.
 */
val SongSaver: Saver<Song?, Any> = listSaver(
    save = {
        if (it == null) emptyList()
        else listOf(
            it.id, it.title, it.artist, it.album, it.albumId, it.track,
            it.dateAdded, it.durationMs, it.fileName, it.folderPath,
        )
    },
    restore = {
        Song(
            id = it[0] as Long,
            title = it[1] as String,
            artist = it[2] as String?,
            album = it[3] as String?,
            albumId = it[4] as Long,
            track = it[5] as Int,
            dateAdded = it[6] as Long,
            durationMs = it[7] as Long,
            fileName = it[8] as String,
            folderPath = it[9] as String,
        )
    },
)

/** A centered message with an optional button. */
@Composable
fun MessageScreen(message: String, buttonText: String? = null, onClick: () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (buttonText != null) Button(onClick = onClick) { Text(buttonText) }
    }
}

@Composable
fun LoadingScreen() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { CircularProgressIndicator() }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

/** The arrow at the top left that goes back. */
@Composable
fun BackButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back))
    }
}
