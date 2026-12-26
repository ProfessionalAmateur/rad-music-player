package com.radmusicplayer

/*
 * The questions asked about playlists: what to call one, which one to add a song to, and whether
 * to really delete one.
 */

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun DeletePlaylistDialog(name: String, onCancel: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.delete_playlist_question)) },
        text = { Text(stringResource(R.string.delete_playlist_warning, name)) },
        confirmButton = {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error,
                ),
            ) { Text(stringResource(R.string.delete)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Returns a function that asks which playlist to add a song to, and then adds it. */
@Composable
fun rememberPlaylistAdder(model: PlaylistViewModel, playlists: List<Playlist>): (Song) -> Unit {
    var adding by remember { mutableStateOf<Song?>(null) }
    var isNaming by remember { mutableStateOf(false) }
    adding?.let { song ->
        // With no playlists yet, go straight to making one.
        if (isNaming || playlists.isEmpty()) {
            NameDialog(
                title = stringResource(R.string.new_playlist),
                label = stringResource(R.string.playlist_name),
                onCancel = { adding = null },
                onSave = {
                    adding = null
                    model.add(model.create(it), song)
                },
            )
        } else {
            AlertDialog(
                onDismissRequest = { adding = null },
                title = { Text(stringResource(R.string.add_to_playlist_title)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        playlists.forEach { playlist ->
                            Choice(playlist.name) {
                                adding = null
                                model.add(playlist.id, song)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { isNaming = true }) {
                        Text(stringResource(R.string.new_playlist_menu))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { adding = null }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
    }
    return {
        isNaming = false
        adding = it
    }
}

@Composable
private fun Choice(name: String, onClick: () -> Unit) {
    Text(
        name,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp),
    )
}
