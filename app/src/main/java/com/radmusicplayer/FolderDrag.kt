package com.radmusicplayer

/*
 * Lets the user drag the main folders into a different order.
 *
 * It starts with a long press on a main folder, which also opens the folder's menu. Lifting the
 * finger leaves the menu open. Moving it closes the menu and picks up the folder instead.
 *
 * While dragging, a simple list of only the main folders covers the normal one. Otherwise an
 * open folder with hundreds of songs would have to be dragged past.
 */

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

private val RowHeight = 56.dp

/** The list with [item] moved to position [index]. */
fun <T> List<T>.withMoved(item: T, index: Int): List<T> {
    val others = this - item
    val place = index.coerceIn(0, others.size)
    return others.take(place) + item + others.drop(place)
}

/** Keeps track of one drag. */
class FolderDrag {
    /** The main folders in their normal order, and what to do with a new order. */
    var folders: List<String> = emptyList()
    var onDropped: (path: String, order: List<String>) -> Unit = { _, _ -> }

    /** The folder being long pressed, which can be picked up by moving the finger. */
    private var ready: String? = null
    val isReady: Boolean get() = ready != null

    /** The folder being dragged, or null. */
    var path by mutableStateOf<String?>(null)
        private set
    var order by mutableStateOf(emptyList<String>())
        private set
    var fingerY by mutableFloatStateOf(0f)

    fun longPressed(path: String) {
        if (folders.size > 1) ready = path
    }

    fun begin() {
        order = folders
        path = ready
    }

    /** Returns whether anything moved. */
    fun moveTo(index: Int): Boolean {
        val moved = order.withMoved(path ?: return false, index)
        if (moved == order) return false
        order = moved
        return true
    }

    fun drop() {
        path?.let { onDropped(it, order) }
        cancel()
    }

    fun cancel() {
        ready = null
        path = null
    }
}

/**
 * Follows the finger. Android offers each touch to the outer parts of the screen first (the
 * "initial pass"), so once a folder is held we can use it up before the list starts scrolling.
 */
fun Modifier.folderDragging(drag: FolderDrag): Modifier = pointerInput(drag) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var heldAt: Offset = down.position
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val finger = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!finger.pressed) {
                    if (drag.path != null) finger.consume()
                    drag.drop()
                    break
                }
                if (!drag.isReady) {
                    heldAt = finger.position
                    continue
                }
                finger.consume()
                drag.fingerY = finger.position.y
                // Fingers are never quite still, so ignore very small movements.
                val distance = (finger.position - heldAt).getDistance()
                if (drag.path == null && distance > viewConfiguration.touchSlop) drag.begin()
            }
        } finally {
            // Also runs if Android interrupts the touch, for example for a phone call.
            drag.cancel()
        }
    }
}

/** The main folders while one is being dragged. Place this on top of the normal list. */
@Composable
fun FolderDragList(drag: FolderDrag, name: @Composable (path: String) -> String) {
    val dragged = drag.path ?: return
    val rowHeight = with(LocalDensity.current) { RowHeight.toPx() }
    val haptics = LocalHapticFeedback.current
    var height by remember { mutableIntStateOf(0) }
    var scrolled by remember { mutableFloatStateOf(0f) }

    // Runs once for every frame drawn, until the drag ends.
    LaunchedEffect(dragged) {
        while (true) {
            withFrameNanos {}
            // With more folders than fit, holding one near an edge scrolls the others.
            val most = (drag.order.size * rowHeight - height).coerceAtLeast(0f)
            val step = when {
                drag.fingerY < rowHeight / 2 -> -rowHeight / 8
                drag.fingerY > height - rowHeight / 2 -> rowHeight / 8
                else -> 0f
            }
            scrolled = (scrolled + step).coerceIn(0f, most)
            val moved = drag.moveTo(((drag.fingerY + scrolled) / rowHeight).toInt())
            if (moved) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Surface(Modifier.fillMaxSize().clipToBounds().onSizeChanged { height = it.height }) {
        Box {
            drag.order.forEachIndexed { index, path ->
                key(path) {
                    // The others slide aside. The dragged one stays under the finger.
                    val place by animateFloatAsState(index * rowHeight)
                    DragRow(
                        name = name(path),
                        isDragged = path == dragged,
                        modifier = Modifier
                            .zIndex(if (path == dragged) 1f else 0f)
                            .offset {
                                val y =
                                    if (path == dragged) drag.fingerY - rowHeight / 2
                                    else place - scrolled
                                IntOffset(0, y.roundToInt())
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun DragRow(name: String, isDragged: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(RowHeight)
            .then(
                if (isDragged) {
                    Modifier
                        .background(colors.secondaryContainer, shape)
                        .border(2.dp, MarkerColor, shape)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_folder), contentDescription = null, tint = colors.primary)
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
