package com.radmusicplayer

/*
 * Keeps the current folder in view at the top of the list while its songs scroll underneath.
 */

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged

/** The line number of the folder directly containing the line at [index], or null if none. */
fun parentFolderIndex(rows: List<TreeRow>, index: Int): Int? {
    val row = rows.getOrNull(index) ?: return null
    // It is the closest line above that is indented less.
    return (index - 1 downTo 0).firstOrNull { rows[it].depth < row.depth }
}

/**
 * Chooses which folder to pin, as a line number.
 *
 * [below] is the first line visible underneath the pinned area, and we pin the folder that
 * contains it. So a subfolder takes over once its own line has slid out of sight, and its
 * parent returns once you scroll past the end of the subfolder.
 *
 * Main folders are not inside anything. When one is next, the folder at the very top of the
 * list ([first]) stays pinned until the new one arrives there.
 */
fun pinnedFolderIndex(rows: List<TreeRow>, first: Int, below: Int): Int? {
    parentFolderIndex(rows, below)?.let { return it }
    val top = rows.getOrNull(first)
    return if (top is TreeRow.Folder && top.expanded) first else parentFolderIndex(rows, first)
}

/**
 * The folder that the back button closes, as a line number, or null when all are closed.
 *
 * The folders around the current song come first, from the inside out, wherever the list has been
 * scrolled to. [playingFolder] is the one that song is in. Once those are closed, it is the pinned
 * folder ([pinned]). If nothing is pinned, it is the closest open one, looking down from the
 * [first] line on screen and then up.
 */
fun folderToClose(rows: List<TreeRow>, first: Int, pinned: Int?, playingFolder: String?): Int? {
    fun isOpen(index: Int) = (rows.getOrNull(index) as? TreeRow.Folder)?.expanded == true
    if (playingFolder != null) {
        // Inner folders are listed below outer ones, so the last match is the innermost.
        val around = rows.indices.lastOrNull {
            isOpen(it) && "$playingFolder/".startsWith((rows[it] as TreeRow.Folder).node.path + "/")
        }
        if (around != null) return around
    }
    if (pinned != null) return pinned
    return (first..rows.lastIndex).firstOrNull(::isOpen)
        ?: (first - 1 downTo 0).firstOrNull(::isOpen)
}

/** Which folder to pin right now, given the [height] of the pinned area, or 0 if not known yet. */
fun LazyListState.pinnedFolder(rows: List<TreeRow>, height: Int): Int? {
    val lines = layoutInfo.visibleItemsInfo
    val first = lines.firstOrNull() ?: return null
    // Lines are about equally tall, so use one of those until ours has been measured.
    val bottom = if (height > 0) height else first.size
    val below = lines.lastOrNull { it.offset <= bottom } ?: first
    return pinnedFolderIndex(rows, first.index, below.index)
}

/**
 * Place this in a Box on top of the list that uses the same [state]. [content] draws the
 * folder, and is given its line number. The size of the pinned area is kept in [height].
 */
@Composable
fun PinnedFolder(
    state: LazyListState,
    rows: List<TreeRow>,
    height: MutableIntState,
    content: @Composable (folder: TreeRow.Folder, index: Int) -> Unit,
) {
    val pinned by remember(state, rows) {
        derivedStateOf { state.pinnedFolder(rows, height.intValue) }
    }
    val index = pinned ?: return
    val folder = rows.getOrNull(index) as? TreeRow.Folder ?: return

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().onSizeChanged { height.intValue = it.height },
    ) {
        Box {
            content(folder, index)
            HorizontalDivider(Modifier.align(Alignment.BottomCenter))
        }
    }
}
