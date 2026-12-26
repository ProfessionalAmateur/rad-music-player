package com.radmusicplayer

/*
 * The Playlists tab: the list of playlists, and the songs inside the one that is open.
 * PlaylistDialogs.kt has the questions it asks, and SongPicker.kt the screen for adding songs.
 */

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private const val BACKUP_NAME = "rad-playlists.json"

@Composable
fun PlaylistsTab(
    model: PlaylistViewModel,
    playlists: List<Playlist>,
    /** Finds playlist songs on the phone, or null while music is loading. */
    index: SongIndex?,
    openId: Long?,
    onOpen: (Long?) -> Unit,
    playing: PlayerState?,
    shuffles: Map<String, Boolean>,
    onToggleShuffle: (String) -> Unit,
    onPlay: (TreeRow.Track) -> Unit,
    onAddSongs: (Playlist) -> Unit,
    songActions: (Song) -> List<SongAction>,
) {
    val open = playlists.find { it.id == openId }
    when {
        index == null -> LoadingScreen()
        open != null -> {
            BackHandler { onOpen(null) }
            OpenPlaylist(
                playlist = open,
                tracks = remember(open, index) { index.tracks(open) },
                playingId = playing?.songId,
                isShuffled = isShuffled(open.key, shuffles),
                onToggleShuffle = { onToggleShuffle(open.key) },
                onPlay = onPlay,
                onAddSongs = { onAddSongs(open) },
                onEdit = { model.change(open.id, it) },
                songActions = songActions,
                onBack = { onOpen(null) },
            )
        }
        else -> AllPlaylists(model, playlists, index, onOpen, playing, shuffles, onToggleShuffle)
    }
}

@Composable
private fun AllPlaylists(
    model: PlaylistViewModel,
    playlists: List<Playlist>,
    index: SongIndex,
    onOpen: (Long) -> Unit,
    playing: PlayerState?,
    shuffles: Map<String, Boolean>,
    onToggleShuffle: (String) -> Unit,
) {
    // null: not asking. The dialogs are shown at the end of this function.
    var isNaming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }

    Column {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { isNaming = true }) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                Text(stringResource(R.string.new_playlist), Modifier.padding(start = 8.dp))
            }
            Box(Modifier.weight(1f))
            BackupMenu(model, canExport = playlists.isNotEmpty())
        }
        RowLine()
        if (playlists.isEmpty()) {
            MessageScreen(stringResource(R.string.no_playlists))
        } else {
            ScrollingList {
                items(playlists, key = { it.id }) { playlist ->
                    val count = remember(playlist, index) { index.tracks(playlist).size }
                    PlaylistRow(
                        playlist = playlist,
                        songCount = count,
                        isPlaying = playing?.folder == playlist.key,
                        isShuffled = isShuffled(playlist.key, shuffles),
                        onToggleShuffle = { onToggleShuffle(playlist.key) },
                        onClick = { onOpen(playlist.id) },
                        onRename = { renaming = playlist },
                        onDelete = { deleting = playlist },
                    )
                    RowLine()
                }
            }
        }
    }

    if (isNaming) {
        NameDialog(
            title = stringResource(R.string.new_playlist),
            label = stringResource(R.string.playlist_name),
            onCancel = { isNaming = false },
            onSave = {
                isNaming = false
                onOpen(model.create(it))
            },
        )
    }
    renaming?.let { playlist ->
        NameDialog(
            title = stringResource(R.string.rename_playlist),
            label = stringResource(R.string.playlist_name),
            current = playlist.name,
            onCancel = { renaming = null },
            onSave = {
                renaming = null
                model.rename(playlist.id, it)
            },
        )
    }
    deleting?.let { playlist ->
        DeletePlaylistDialog(
            name = playlist.name,
            onCancel = { deleting = null },
            onDelete = {
                deleting = null
                model.delete(playlist.id)
            },
        )
    }
}

/** Export and import. Android's own file screen picks the file, so no extra access is needed. */
@Composable
private fun BackupMenu(model: PlaylistViewModel, canExport: Boolean) {
    var menuOpen by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { file -> if (file != null) model.export(file) }
    val import = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { file -> if (file != null) model.import(file) }

    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_options))
        }
        PopupMenu(isOpen = menuOpen, onClose = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.export_playlists)) },
                enabled = canExport,
                onClick = {
                    menuOpen = false
                    export.launch(BACKUP_NAME)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.import_playlists)) },
                onClick = {
                    menuOpen = false
                    // Some file apps mislabel JSON files, so allow any kind and check it later.
                    import.launch(arrayOf("*/*"))
                },
            )
        }
    }
}

/** One playlist. Tap to open it, or long press to rename or delete it. */
@Composable
private fun PlaylistRow(
    playlist: Playlist,
    songCount: Int,
    isPlaying: Boolean,
    isShuffled: Boolean,
    onToggleShuffle: () -> Unit,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (menuOpen) colors.secondaryContainer else Color.Transparent)
            .playingOutline(isPlaying)
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.playlist_options),
                onLongClick = { menuOpen = true },
            )
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_playlist),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(28.dp),
        )
        Column(Modifier.weight(1f)) {
            NameAndCount(playlist.name, songCount)
            PopupMenu(isOpen = menuOpen, onClose = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.rename_playlist_menu)) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete_playlist), color = colors.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
        ShuffleButton(isShuffled, onToggleShuffle)
    }
}

@Composable
private fun NameAndCount(name: String, songCount: Int) {
    Text(
        name,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        pluralStringResource(R.plurals.song_count, songCount, songCount),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The songs in one playlist, under a heading that stays in place while scrolling. */
@Composable
private fun OpenPlaylist(
    playlist: Playlist,
    tracks: List<PlaylistTrack>,
    playingId: Long?,
    isShuffled: Boolean,
    onToggleShuffle: () -> Unit,
    onPlay: (TreeRow.Track) -> Unit,
    onAddSongs: () -> Unit,
    onEdit: ((Playlist) -> Playlist) -> Unit,
    songActions: (Song) -> List<SongAction>,
    onBack: () -> Unit,
) {
    val queue = remember(tracks) { tracks.map { it.song } }
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(start = 4.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack)
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                NameAndCount(playlist.name, tracks.size)
            }
            ShuffleButton(isShuffled, onToggleShuffle)
            IconButton(onClick = onAddSongs) {
                Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_songs))
            }
        }
        RowLine()
        val missing = playlist.songs.size - tracks.size
        if (missing > 0) {
            Text(
                pluralStringResource(R.plurals.missing_songs, missing, missing),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        if (playlist.songs.isEmpty()) {
            MessageScreen(
                stringResource(R.string.empty_playlist),
                stringResource(R.string.add_songs),
                onAddSongs,
            )
        } else {
            ScrollingList {
                itemsIndexed(tracks, key = { _, track -> track.song.id }) { i, track ->
                    val row = TreeRow.Track(track.song, depth = 0, queue, playlist.key)
                    SongRow(
                        row = row,
                        isPlaying = track.song.id == playingId,
                        onClick = { onPlay(row) },
                        actions = songActions(track.song) + listOfNotNull(
                            tracks.getOrNull(i - 1)?.let { above ->
                                SongAction(R.string.move_up) {
                                    onEdit { it.swapped(track.entry, above.entry) }
                                }
                            },
                            tracks.getOrNull(i + 1)?.let { below ->
                                SongAction(R.string.move_down) {
                                    onEdit { it.swapped(track.entry, below.entry) }
                                }
                            },
                            SongAction(R.string.remove_from_playlist) {
                                onEdit { it.without(track.entry.path) }
                            },
                        ),
                    )
                    RowLine()
                }
            }
        }
    }
}
