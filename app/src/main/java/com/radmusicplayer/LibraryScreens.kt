@file:OptIn(ExperimentalMaterial3Api::class)

package com.radmusicplayer

/*
 * The main screen: the bar at the top, the tabs, and the list of folders and songs.
 * ListRows.kt draws the lines in that list.
 *
 * Screens do not change data themselves. They are given data to show and functions to call,
 * such as onToggle, when something is tapped. LibraryViewModel does the actual work.
 */

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.first

/** The current song's folder path, and the buttons at the top right. Also on the driving screen. */
@Composable
fun MainTopBar(
    playingFolder: String?,
    selected: Set<String>,
    names: Map<String, String>,
    onSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    TopAppBar(
        // The path takes the place of the app's name, which saves a line.
        title = {
            if (playingFolder != null) {
                FolderPath(foldersInPath(playingFolder, selected), names)
            } else {
                Text(stringResource(R.string.app_name))
            }
        },
        // Lower than usual, to leave more room for the list.
        expandedHeight = 48.dp,
        actions = {
            SleepTimerButton()
            IconButton(onClick = onSearch) {
                Icon(
                    painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.search),
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(
                    painterResource(R.drawable.ic_settings),
                    contentDescription = stringResource(R.string.settings),
                )
            }
        },
    )
}

/** What can be done with a folder, given its path. LibraryViewModel does the work. */
class FolderActions(
    /** Given the main folders in their new order. */
    val onReorder: (List<String>) -> Unit,
    val onRename: (String) -> Unit,
    val onSort: (String, SongSort) -> Unit,
    val onToggleFlattened: (String) -> Unit,
    val onToggleShuffle: (String) -> Unit,
)

/**
 * The main screen: chosen folders and the songs inside them. [playingFolder] is where the current
 * song's file is.
 */
@Composable
fun LibraryScreen(
    allFolders: List<FolderNode>?,
    choices: LibraryChoices,
    folderActions: FolderActions,
    onOpenSettings: () -> Unit,
    onChooseFolders: () -> Unit,
    playing: PlayerState?,
    playingFolder: String?,
    onPlay: (TreeRow.Track) -> Unit,
    songActions: (Song) -> List<SongAction>,
    onSearch: () -> Unit,
    isOnPlaylists: Boolean,
    onTab: (isPlaylists: Boolean) -> Unit,
    playlistsTab: @Composable () -> Unit,
    showRequests: Int,
    shouldShowPlaying: () -> Boolean,
    backClosesFolders: Boolean,
    onCloseApp: () -> Unit,
    onPlayingShown: () -> Unit,
    playerPanel: @Composable () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // Kept here, outside the tabs, so the list stays where it was after visiting Playlists.
    val listState = rememberLazyListState()
    val playingId = playing?.songId
    // Back asks before closing the app. When several of these are active, Android uses the one
    // added last, so the ones further down that close a folder or playlist go first.
    var isAskingToClose by rememberSaveable { mutableStateOf(false) }
    BackHandler { isAskingToClose = true }
    if (isAskingToClose) {
        CloseAppDialog(
            isMusicPlaying = playing?.isPlaying == true,
            onCancel = { isAskingToClose = false },
            onClose = onCloseApp,
        )
    }
    Scaffold(
        topBar = {
            MainTopBar(playingFolder, choices.selected, choices.names, onSearch, onOpenSettings)
        },
        bottomBar = playerPanel,
    ) { padding ->
        Column(Modifier.padding(padding)) {
            LibraryTabs(isOnPlaylists, onTab)
            if (isOnPlaylists) {
                playlistsTab()
                return@Column
            }

            val folders = remember(allFolders, choices.selected, choices.order) {
                allFolders?.let { chosenFolders(it, choices) }
            }
            when {
                folders == null -> LoadingScreen()
                choices.selected.isEmpty() -> MessageScreen(
                    stringResource(R.string.no_folders_chosen),
                    stringResource(R.string.choose_folders),
                    onChooseFolders,
                )
                folders.isEmpty() -> MessageScreen(
                    stringResource(R.string.folders_empty),
                    stringResource(R.string.choose_folders),
                    onChooseFolders,
                )
                else -> {
                    // "remember" reuses the result until one of the values in brackets changes.
                    val listOrders = remember(choices.flattened, choices.sorts) {
                        choices.flattened.associateWith { choices.sorts[it] ?: SongSort.FOLDER }
                    }
                    val rows = remember(folders, expanded, listOrders) {
                        visibleRows(folders, expanded.toSet(), includeSongs = true, listOrders)
                    }
                    // When the app opens, or the song name is double tapped: open the folders above
                    // the current song, then scroll to it.
                    LaunchedEffect(playingId, playingFolder, showRequests) {
                        if (playingFolder == null || !shouldShowPlaying()) return@LaunchedEffect
                        val needed =
                            foldersToOpen(playingFolder, choices.selected, choices.flattened)
                        expanded = (expanded + needed).distinct()
                        val index = visibleRows(folders, expanded.toSet(), true, listOrders)
                            .indexOfFirst { it is TreeRow.Track && it.song.id == playingId }
                        if (index >= 0) {
                            // Wait for the opened folders to appear in the list.
                            snapshotFlow { listState.layoutInfo.totalItemsCount }
                                .first { it > index }
                            // A third of the way down, so the songs before it can be seen too.
                            val gap = listState.layoutInfo.viewportSize.height / 3
                            listState.scrollToItem(index, -gap)
                        }
                        onPlayingShown()
                    }

                    val resources = LocalResources.current
                    fun nameOf(path: String) = resources.folderName(path, choices.names)

                    // The buttons on a folder's line, shared by the list and the pinned folder.
                    // onRearranged runs after a change that puts the songs in a new order.
                    val folderButtons: @Composable (TreeRow.Folder, () -> Unit) -> Unit =
                        { row, onRearranged ->
                            val path = row.node.path
                            ShuffleButton(isShuffled(path, choices.shuffles)) {
                                folderActions.onToggleShuffle(path)
                            }
                            if (row.depth == 0 && row.node.folders.isNotEmpty()) {
                                if (path in choices.flattened) {
                                    SortButton(choices.sorts[path] ?: SongSort.FOLDER) {
                                        folderActions.onSort(path, it)
                                        onRearranged()
                                    }
                                }
                                FlattenButton(path in choices.flattened) {
                                    folderActions.onToggleFlattened(path)
                                    // Open the folder so the change is visible.
                                    if (path !in expanded) expanded = expanded + path
                                    onRearranged()
                                }
                            }
                        }

                    // After a drag, the moved folder, so the list can go to its new place.
                    var dropped by remember { mutableStateOf<String?>(null) }
                    val drag = remember { FolderDrag() }
                    SideEffect {
                        drag.folders = folders.map { it.path }
                        drag.onDropped = { path, newOrder ->
                            folderActions.onReorder(newOrder)
                            dropped = path
                        }
                    }
                    LaunchedEffect(dropped, rows) {
                        val path = dropped ?: return@LaunchedEffect
                        val index = rows.indexOfFirst { it is TreeRow.Folder && it.node.path == path }
                        if (index >= 0) listState.scrollToItem(index)
                        dropped = null
                    }

                    // Goes to a folder's own line. If it is inside another folder, that one gets
                    // pinned, so leave room for it above.
                    val pinnedHeight = remember { mutableIntStateOf(0) }
                    fun goTo(index: Int) = listState.requestScrollToItem(
                        index,
                        if (rows[index].depth > 0) -pinnedHeight.intValue else 0,
                    )

                    // The phone's back button closes one folder at a time, starting with the one the
                    // current song is in. Once all are closed this is switched off, so back asks
                    // whether to close the app.
                    val canClose = rows.any { it is TreeRow.Folder && it.expanded }
                    BackHandler(enabled = backClosesFolders && canClose) {
                        val pinned = listState.pinnedFolder(rows, pinnedHeight.intValue)
                        val first = listState.firstVisibleItemIndex
                        val index = folderToClose(rows, first, pinned, playingFolder)
                        val folder = index?.let(rows::getOrNull) as? TreeRow.Folder
                        if (folder != null) {
                            expanded = expanded - folder.node.path
                            // Go to its line, unless that can be seen already.
                            val isOnScreen =
                                listState.layoutInfo.visibleItemsInfo.any { it.index == index }
                            if (pinned != null || !isOnScreen) goTo(index)
                        }
                    }

                    val folderRowHeight = with(LocalDensity.current) { FolderRowHeight.roundToPx() }
                    Box(Modifier.fillMaxSize().folderDragging(drag)) {
                        ScrollingList(
                            state = listState,
                            // Leave room for the pinned folder whenever one is open, even if it is
                            // not pinned right now. Otherwise the bar jumps as folders come and go.
                            coveredHeight = {
                                if (canClose) maxOf(pinnedHeight.intValue, folderRowHeight) else 0
                            },
                            overlay = {
                                PinnedFolder(listState, rows, pinnedHeight) { row, index ->
                                    FolderRow(
                                        row = row,
                                        name = nameOf(row.node.path),
                                        onRename = { folderActions.onRename(row.node.path) },
                                        drag = drag,
                                        onExpand = {
                                            expanded = expanded - row.node.path
                                            goTo(index)
                                        },
                                        trailing = { folderButtons(row) { goTo(index) } },
                                    )
                                }
                            },
                        ) {
                            items(rows, key = ::rowKey, contentType = ::rowType) { row ->
                                val isPlaying = row.isPlaying(playingId, playingFolder)
                                when (row) {
                                    is TreeRow.Folder -> FolderRow(
                                        row = row,
                                        name = nameOf(row.node.path),
                                        onRename = { folderActions.onRename(row.node.path) },
                                        drag = drag,
                                        isPlaying = isPlaying,
                                        onExpand = { expanded = expanded.toggled(row.node.path) },
                                        trailing = { folderButtons(row) {} },
                                    )
                                    is TreeRow.Track -> SongRow(
                                        row = row,
                                        isPlaying = isPlaying,
                                        onClick = { onPlay(row) },
                                        actions = songActions(row.song),
                                    )
                                }
                                RowLine()
                            }
                        }
                        FolderDragList(drag) { nameOf(it) }
                    }
                }
            }
        }
    }
}

/**
 * Asks before the back button closes the app, and warns if that would stop the music. Pressing back
 * once more closes it, and tapping outside the popup cancels.
 */
@Composable
private fun CloseAppDialog(isMusicPlaying: Boolean, onCancel: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        // Otherwise the popup would treat the back button as "cancel".
        properties = DialogProperties(dismissOnBackPress = false),
        title = {
            // Must be inside the popup, because that is what receives the back button now.
            BackHandler(onBack = onClose)
            Text(stringResource(R.string.close_app_question))
        },
        text = if (isMusicPlaying) {
            { Text(stringResource(R.string.close_app_stops_music)) }
        } else null,
        confirmButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.close_app)) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Switches between folders and playlists. */
@Composable
private fun LibraryTabs(isOnPlaylists: Boolean, onTab: (isPlaylists: Boolean) -> Unit) {
    val current = if (isOnPlaylists) 1 else 0
    SecondaryTabRow(
        selectedTabIndex = current,
        containerColor = Color.Transparent,
        indicator = {
            TabRowDefaults.SecondaryIndicator(
                Modifier.tabIndicatorOffset(current),
                color = MarkerColor,
            )
        },
    ) {
        Tab(selected = !isOnPlaylists, onClick = { onTab(false) }) { TabName(R.string.folders) }
        Tab(selected = isOnPlaylists, onClick = { onTab(true) }) { TabName(R.string.playlists) }
    }
}

/** Lower than a standard tab, but still tall enough to tap easily. */
@Composable
private fun TabName(@StringRes name: Int) {
    Box(Modifier.height(40.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(name), style = MaterialTheme.typography.titleSmall)
    }
}

/** Bright when shuffle is on, dim when songs play in order. */
@Composable
fun ShuffleButton(isOn: Boolean, onClick: () -> Unit) {
    IconToggleButton(checked = isOn, onCheckedChange = { onClick() }) {
        Icon(
            painterResource(R.drawable.ic_shuffle),
            contentDescription = stringResource(R.string.shuffle),
            tint =
                if (isOn) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
    }
}

/**
 * Switches between a straight list and the folder tree. The icon shows the current layout, while
 * the description, read aloud by screen readers, says what a tap does.
 */
@Composable
private fun FlattenButton(isFlat: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painterResource(if (isFlat) R.drawable.ic_list else R.drawable.ic_folder),
            contentDescription = stringResource(
                if (isFlat) R.string.show_as_tree else R.string.show_as_list
            ),
        )
    }
}

/** Opens a menu of sort orders, with the current one marked. */
@Composable
private fun SortButton(current: SongSort, onSort: (SongSort) -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menuOpen = true }) {
            Icon(
                painterResource(R.drawable.ic_sort),
                contentDescription = stringResource(R.string.sort_songs),
            )
        }
        ChoiceMenu(
            isOpen = menuOpen,
            choices = SongSort.entries,
            current = current,
            label = { stringResource(sortLabel(it)) },
            onChoose = onSort,
            onClose = { menuOpen = false },
        )
    }
}

private fun sortLabel(sort: SongSort): Int = when (sort) {
    SongSort.FOLDER -> R.string.sort_folder
    SongSort.ALBUM -> R.string.sort_album
    SongSort.ARTIST -> R.string.sort_artist
    SongSort.TITLE -> R.string.sort_title
    SongSort.NEWEST -> R.string.sort_newest
    SongSort.OLDEST -> R.string.sort_oldest
}

/**
 * The folders leading to the current song, for the title bar. If they do not fit on two lines,
 * the outer folders are left out, because the innermost ones say the most.
 */
@Composable
private fun FolderPath(folders: List<String>, displayNames: Map<String, String>) {
    val resources = LocalResources.current
    val names = folders.map { resources.folderName(it, displayNames) }
    // How many outer folders to leave out. Starts again when the path changes.
    var hidden by remember(names) { mutableIntStateOf(0) }
    val shown = if (hidden == 0) names else listOf("…") + names.drop(hidden)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_folder),
            contentDescription = stringResource(R.string.current_song_folder),
            tint = MarkerColor,
            modifier = Modifier.size(20.dp),
        )
        Text(
            shown.joinToString(" › "),
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (it.hasVisualOverflow && hidden < names.size - 1) hidden++ },
        )
    }
}
