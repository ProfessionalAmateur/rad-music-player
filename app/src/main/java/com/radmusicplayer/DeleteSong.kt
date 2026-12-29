package com.radmusicplayer

/*
 * Permanently deletes a song file from the phone.
 *
 * There are two safety steps. First we ask "are you sure?". Then Android shows its own prompt,
 * because an app may not delete files it did not create without the user's approval. We never
 * delete the file ourselves: Android does it, and only after the user agrees.
 */

import android.app.Activity
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val NO_SONG = -1L
private val CoverSize = 64.dp

/**
 * Returns a function that starts deleting a song by asking the user to confirm.
 * [onDeleted] is called with the song's ID, and only once the file is really gone.
 */
@Composable
fun rememberSongDeleter(onDeleted: (Long) -> Unit): (Song) -> Unit {
    val context = LocalContext.current
    var asking by remember { mutableStateOf<Song?>(null) }
    // Saved so we still know which song it was if the phone rotates during Android's prompt.
    var deletingId by rememberSaveable { mutableLongStateOf(NO_SONG) }

    val androidPrompt = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && deletingId != NO_SONG) onDeleted(deletingId)
        deletingId = NO_SONG
    }

    asking?.let { song ->
        DeleteQuestion(
            song,
            onCancel = { asking = null },
            onDelete = {
                asking = null
                deletingId = song.id
                val request = MediaStore.createDeleteRequest(
                    context.contentResolver,
                    listOf(songAddress(song.id)),
                )
                androidPrompt.launch(IntentSenderRequest.Builder(request).build())
            },
        )
    }
    return { asking = it }
}

/** Asks "are you sure?", with the song's cover and title. Smaller than Android's usual box. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeleteQuestion(song: Song, onCancel: () -> Unit, onDelete: () -> Unit) {
    BasicAlertDialog(onDismissRequest = onCancel, Modifier.widthIn(max = 312.dp)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(Modifier.padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp)) {
                Text(
                    stringResource(R.string.delete_question),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    // Stays on one line by shrinking, for example when the phone uses large text.
                    autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 18.sp),
                    maxLines = 1,
                )
                Row(
                    Modifier.padding(top = 12.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Looking for the cover here also gives Android a head start for its prompt.
                    Cover(song.id, CoverSize, Modifier.size(CoverSize))
                    Text(
                        song.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // A wide gap, so Cancel is not mistaken for the button that deletes.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.End),
                ) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
                    TextButton(
                        onClick = onDelete,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) { Text(stringResource(R.string.delete_permanently)) }
                }
            }
        }
    }
}
