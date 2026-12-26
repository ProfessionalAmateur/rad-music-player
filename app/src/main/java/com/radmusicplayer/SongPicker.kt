@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The screen for adding songs to a playlist: the folder tree, with a checkbox on every line.
 */

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun SongPicker(
    playlist: Playlist,
    folders: List<FolderNode>,
    names: Map<String, String>,
    onAdd: (List<Song>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Song IDs in the order they were ticked, which becomes their order in the playlist.
    var picked by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    val pickedSet = remember(picked) { picked.toSet() }

    val songs = remember(folders) {
        folders.flatMap { it.allSongs(SongSort.FOLDER) }.associateBy { it.id }
    }
    val alreadyIn = remember(playlist, songs) {
        SongIndex(songs.values.toList()).tracks(playlist).map { it.song.id }.toSet()
    }
    val rows = remember(folders, expanded) {
        visibleRows(folders, expanded.toSet(), includeSongs = true)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.add_songs_to, playlist.name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(
                        onClick = { onAdd(picked.mapNotNull(songs::get)) },
                        enabled = picked.isNotEmpty(),
                    ) { Text(stringResource(R.string.add_count, picked.size)) }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ScrollingList {
                items(rows, key = ::rowKey) { row ->
                    when (row) {
                        is TreeRow.Folder -> {
                            val inside = remember(row.node, alreadyIn) {
                                row.node.allSongs(SongSort.FOLDER).map { it.id } - alreadyIn
                            }
                            FolderRow(
                                row = row,
                                name = LocalResources.current.folderName(row.node.path, names),
                                onExpand = { expanded = expanded.toggled(row.node.path) },
                                trailing = {
                                    // Ticks or unticks everything in the folder at once.
                                    Checkbox(
                                        checked = pickedSet.containsAll(inside),
                                        enabled = inside.isNotEmpty(),
                                        onCheckedChange = { on ->
                                            val others = picked - inside.toSet()
                                            picked = if (on) others + inside else others
                                        },
                                    )
                                },
                            )
                        }
                        is TreeRow.Track -> PickRow(
                            row = row,
                            isPicked = row.song.id in pickedSet || row.song.id in alreadyIn,
                            canChange = row.song.id !in alreadyIn,
                            onToggle = {
                                val id = row.song.id
                                picked = if (id in pickedSet) picked - id else picked + id
                            },
                        )
                    }
                    RowLine()
                }
            }
        }
    }
}

@Composable
private fun PickRow(
    row: TreeRow.Track,
    isPicked: Boolean,
    canChange: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(
                value = isPicked,
                enabled = canChange,
                role = Role.Checkbox,
                onValueChange = { onToggle() },
            )
            .heightIn(min = SongRowHeight)
            .padding(start = (16 + row.depth * 16).dp, end = 36.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.song.title,
                color = MaterialTheme.colorScheme.songTitle,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.song.artist?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.songDetails,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Checkbox(checked = isPicked, onCheckedChange = null, enabled = canChange)
    }
}
