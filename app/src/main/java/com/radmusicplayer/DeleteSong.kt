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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

private const val NO_SONG = -1L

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
        AlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.delete_question)) },
            text = { Text(stringResource(R.string.delete_warning, song.title, song.fileName)) },
            confirmButton = {
                TextButton(
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    onClick = {
                        asking = null
                        deletingId = song.id
                        val request = MediaStore.createDeleteRequest(
                            context.contentResolver,
                            listOf(songAddress(song.id)),
                        )
                        androidPrompt.launch(IntentSenderRequest.Builder(request).build())
                    },
                ) { Text(stringResource(R.string.delete_permanently)) }
            },
            dismissButton = {
                TextButton(onClick = { asking = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    return { asking = it }
}
