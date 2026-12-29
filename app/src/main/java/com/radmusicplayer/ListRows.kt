package com.radmusicplayer

/*
 * The lines that lists are made of: folders and songs, with their long press menus. The main
 * screen, playlists, search and Settings all use these, so they look the same everywhere.
 */

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The heights of rows in lists. The two lines of text need 40, and the rest is space around them.
// Larger text on the phone makes the rows grow.
val FolderRowHeight = 44.dp
val SongRowHeight = 48.dp

/** Lines start further to the right for each folder they are inside. */
fun rowIndent(depth: Int): Dp = (16 + depth * 16).dp

/**
 * One folder line. [trailing] is whatever goes at the right, such as buttons or a checkbox.
 * With [onRename], a long press opens a menu for changing the name shown.
 */
@Composable
fun FolderRow(
    row: TreeRow.Folder,
    name: String,
    onExpand: () -> Unit,
    onRename: (() -> Unit)? = null,
    canExpand: Boolean = true,
    isPlaying: Boolean = false,
    drag: FolderDrag? = null,
    trailing: @Composable () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    // The long press that opens the menu can turn into a drag, and then the menu should go.
    val isDragging = drag?.path != null
    LaunchedEffect(isDragging) { if (isDragging) menuOpen = false }
    val menuTint = MaterialTheme.colorScheme.secondaryContainer
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (menuOpen) menuTint else Color.Transparent)
            .playingOutline(isPlaying)
            .combinedClickable(
                enabled = canExpand,
                onClickLabel = stringResource(
                    if (row.expanded) R.string.close_folder else R.string.open_folder
                ),
                onClick = onExpand,
                onLongClickLabel = onRename?.let { stringResource(R.string.folder_options) },
                onLongClick = onRename?.let {
                    {
                        menuOpen = true
                        // Only main folders can be dragged.
                        if (row.depth == 0) drag?.longPressed(row.node.path)
                    }
                },
            )
            .heightIn(min = FolderRowHeight)
            .padding(start = rowIndent(row.depth), end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(if (canExpand) R.drawable.ic_chevron else R.drawable.ic_folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.rotate(if (canExpand && row.expanded) 90f else 0f),
        )
        Column(Modifier.weight(1f)) {
            NameAndCount(name, row.node.songCount)
            PopupMenu(isOpen = menuOpen, onClose = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.change_name)) },
                    onClick = {
                        menuOpen = false
                        onRename?.invoke()
                    },
                )
            }
        }
        // Buttons normally insist on 48, which would stretch the row.
        CompositionLocalProvider(
            LocalMinimumInteractiveComponentSize provides FolderRowHeight,
            content = trailing,
        )
    }
}

/** The two lines of text for a folder or playlist. */
@Composable
fun NameAndCount(name: String, songCount: Int) {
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

/** The two lines of text for a song. The second is left out if there are no [details]. */
@Composable
fun TitleAndDetails(
    title: String,
    details: String?,
    titleColor: Color = MaterialTheme.colorScheme.songTitle,
    detailsColor: Color = MaterialTheme.colorScheme.songDetails,
) {
    Text(
        title,
        color = titleColor,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (!details.isNullOrEmpty()) {
        Text(
            details,
            style = MaterialTheme.typography.bodySmall,
            color = detailsColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One line in a song's long press menu. */
class SongAction(
    @StringRes val label: Int,
    val isDangerous: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * One song line: title, artist and album, and length. A long press opens a menu of [actions],
 * which differ from place to place: only a playlist, for example, has "Remove from playlist".
 */
@Composable
fun SongRow(
    row: TreeRow.Track,
    isPlaying: Boolean,
    onClick: () -> Unit,
    actions: List<SongAction>,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    // The softer song colors are hard to read on the tint, so use the normal ones there.
    val titleColor = if (menuOpen) colors.onSurface else colors.songTitle
    val detailsColor = if (menuOpen) colors.onSurfaceVariant else colors.songDetails
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Tints the song while its menu is open, to show which one it is for.
            .background(if (menuOpen) colors.secondaryContainer else Color.Transparent)
            .playingOutline(isPlaying)
            .combinedClickable(
                onClickLabel = stringResource(R.string.play),
                onClick = onClick,
                onLongClickLabel = stringResource(R.string.song_options),
                onLongClick = { menuOpen = true },
            )
            .semantics { selected = isPlaying }
            .heightIn(min = SongRowHeight)
            .padding(start = rowIndent(row.depth), end = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            TitleAndDetails(
                title = row.song.title,
                details = listOfNotNull(row.song.artist, row.song.album).joinToString(" • "),
                titleColor = if (isPlaying) colors.primary else titleColor,
                detailsColor = detailsColor,
            )
        }
        // The menu opens next to whatever shares its Box.
        Box {
            Text(
                formatDuration(row.song.durationMs),
                style = MaterialTheme.typography.bodySmall,
                color = detailsColor,
            )
            PopupMenu(isOpen = menuOpen, onClose = { menuOpen = false }) {
                actions.forEach { action ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(action.label),
                                color = if (action.isDangerous) colors.error else Color.Unspecified,
                            )
                        },
                        onClick = {
                            menuOpen = false
                            action.onClick()
                        },
                    )
                }
            }
        }
    }
}

/** The app's menu style: a dusty blue that stands out from the list, outlined in orange. */
@Composable
fun PopupMenu(
    isOpen: Boolean,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = isOpen,
        onDismissRequest = onClose,
        shape = RoundedCornerShape(8.dp),
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(1.dp, MarkerColor),
        content = content,
    )
}

/** A menu for picking one of [choices], with the [current] one marked. */
@Composable
fun <T> ChoiceMenu(
    isOpen: Boolean,
    choices: List<T>,
    current: T,
    label: @Composable (T) -> String,
    onChoose: (T) -> Unit,
    onClose: () -> Unit,
) {
    PopupMenu(isOpen, onClose) {
        choices.forEach { choice ->
            DropdownMenuItem(
                text = { Text(label(choice)) },
                leadingIcon = { RadioButton(selected = choice == current, onClick = null) },
                onClick = {
                    onClose()
                    onChoose(choice)
                },
            )
        }
    }
}

/** The line between rows. "Hairline" is a single pixel, the thinnest the screen can draw. */
@Composable
fun RowLine() {
    HorizontalDivider(thickness = Dp.Hairline, color = MaterialTheme.colorScheme.outlineVariant)
}

/** An outline in the seek bar marker's orange, around whatever is playing. */
fun Modifier.playingOutline(isPlaying: Boolean): Modifier =
    if (!isPlaying) this
    else padding(horizontal = 4.dp).border(2.dp, MarkerColor, RoundedCornerShape(8.dp))

/** A unique name for each row, so the list can track rows as they move. */
fun rowKey(row: TreeRow): String = when (row) {
    is TreeRow.Folder -> "folder:${row.node.path}"
    is TreeRow.Track -> "song:${row.song.folderPath}:${row.song.id}"
}

/** Whether a row is a folder or a song, so the list can reuse a row for another of the same kind. */
fun rowType(row: TreeRow): Any = row::class

/** Adds the item if it is missing, or removes it if it is there. */
fun List<String>.toggled(item: String) = if (item in this) this - item else this + item
