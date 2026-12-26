package com.radmusicplayer

/*
 * A scroll bar for long lists. Compose does not include one for Android, so this is our own.
 *
 * It appears while a list that does not fit on screen is being scrolled, and can be dragged to move
 * quickly. It fades away shortly after the list stops.
 */

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How long the bar stays after scrolling stops, in milliseconds. Leaves time to grab it. */
private const val HIDE_DELAY_MS = 1200L

/** Where the handle sits (0 is the top, 1 is the bottom) and how much of the list is visible. */
data class ScrollPosition(val fraction: Float, val visibleFraction: Float)

/** A row that is at least partly on screen. [top] is its distance from the top, in pixels. */
data class VisibleRow(val index: Int, val top: Int, val height: Int)

/**
 * Works out the handle's position from the [rows] on screen, or null if everything fits.
 *
 * It compares how many rows are hidden above and below, counting a row that is half off screen as
 * half a row. That changes little by little as the list moves, so the handle glides evenly even
 * though folders and songs differ in height.
 */
fun scrollPosition(totalRows: Int, rows: List<VisibleRow>, screenHeight: Int): ScrollPosition? {
    val first = rows.firstOrNull() ?: return null
    val last = rows.last()
    if (first.height <= 0 || last.height <= 0) return null
    val above = first.index + (-first.top).coerceAtLeast(0).toFloat() / first.height
    val cutOff = (last.top + last.height - screenHeight).coerceAtLeast(0)
    val below = totalRows - 1 - last.index + cutOff.toFloat() / last.height
    val hidden = above + below
    if (hidden <= 0f) return null
    return ScrollPosition(above / hidden, 1 - hidden / totalRows)
}

private fun LazyListState.position() = scrollPosition(
    totalRows = layoutInfo.totalItemsCount,
    rows = layoutInfo.visibleItemsInfo.map { VisibleRow(it.index, it.offset, it.size) },
    screenHeight = layoutInfo.viewportEndOffset,
)

/** Place this in a Box on top of a LazyColumn that uses the same [state]. */
@Composable
fun ScrollBar(state: LazyListState, modifier: Modifier = Modifier) {
    // "derivedStateOf" redraws the bar only when the calculated position really changes.
    val current by remember(state) { derivedStateOf { state.position() } }
    val position = current ?: return
    // The number of rows that fit varies a little with their heights. Keep the handle the same size
    // while scrolling, and work it out again only when the list or the space for it changes.
    val space by remember(state) {
        derivedStateOf { state.layoutInfo.totalItemsCount to state.layoutInfo.viewportSize.height }
    }
    val visibleFraction = remember(space) { position.visibleFraction }
    val scope = rememberCoroutineScope()

    // Show the bar while it is in use, then wait a moment before fading it out. Scrolling again
    // during the wait cancels it, because LaunchedEffect restarts when "inUse" changes.
    var dragging by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val inUse = dragging || state.isScrollInProgress
    LaunchedEffect(inUse) {
        if (!inUse) delay(HIDE_DELAY_MS)
        shown = inUse
    }
    val opacity by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(if (shown) 100 else 400),
        label = "scroll bar",
    )

    BoxWithConstraints(modifier.fillMaxHeight().width(24.dp)) {
        val trackHeight = constraints.maxHeight.toFloat()
        val minHandle = with(LocalDensity.current) { 48.dp.toPx() }
        val handleHeight = (trackHeight * visibleFraction)
            .coerceIn(minOf(minHandle, trackHeight), trackHeight)
        // How far the handle can travel. The drag code below always needs the latest value.
        val travel by rememberUpdatedState(trackHeight - handleHeight)

        var dragY by remember { mutableFloatStateOf(0f) }
        // While dragging, follow the finger exactly instead of the estimated list position.
        val handleY = if (dragging) dragY.coerceIn(0f, travel) else position.fraction * travel
        val startY by rememberUpdatedState(handleY)

        val dragState = rememberDraggableState { change ->
            dragY = (dragY + change).coerceIn(0f, travel)
            if (travel > 0f) {
                val hiddenRows = state.layoutInfo.totalItemsCount * (1 - visibleFraction)
                val target = (dragY / travel * hiddenRows).coerceAtLeast(0f)
                val row = target.toInt()
                val rowHeight = state.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                scope.launch { state.scrollToItem(row, ((target - row) * rowHeight).roundToInt()) }
            }
        }

        // The outer box is wide enough to grab with a thumb; the visible bar inside is slimmer.
        Box(
            Modifier
                .offset { IntOffset(0, handleY.roundToInt()) }
                .width(24.dp)
                .height(with(LocalDensity.current) { handleHeight.toDp() })
                .graphicsLayer { alpha = opacity }
                // A hidden bar must not react to touch, or it would block the buttons beneath it.
                .then(
                    if (!shown) Modifier
                    else Modifier.draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        startDragImmediately = true,
                        onDragStarted = {
                            dragY = startY
                            dragging = true
                        },
                        onDragStopped = { dragging = false },
                    )
                ),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Box(
                Modifier
                    .offset(x = (-4).dp)
                    .width(if (dragging) 8.dp else 5.dp)
                    .fillMaxHeight()
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = if (dragging) 1f else 0.6f),
                        CircleShape,
                    )
            )
        }
    }
}

/**
 * A list with a scroll bar, and optionally an [overlay] drawn on top of it. [coveredHeight] is how
 * much of the top the overlay covers, in pixels, so the scroll bar can stay out of it.
 * LazyColumn only draws rows on screen, so long lists stay fast.
 */
@Composable
fun ScrollingList(
    state: LazyListState = rememberLazyListState(),
    coveredHeight: () -> Int = { 0 },
    overlay: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    // Clipping stops the pinned folder from being drawn over the area above the list.
    Box(Modifier.fillMaxSize().clipToBounds()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, content = content)
        overlay()
        val currentHeight by rememberUpdatedState(coveredHeight)
        val covered by remember { derivedStateOf { currentHeight() } }
        val top = with(LocalDensity.current) { covered.toDp() }
        ScrollBar(state, Modifier.align(Alignment.CenterEnd).padding(top = top))
    }
}
