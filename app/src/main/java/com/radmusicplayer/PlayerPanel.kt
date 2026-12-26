package com.radmusicplayer

/*
 * The panel at the bottom of the main screen: seek bar, song name and playback buttons.
 */

import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Bright burnt orange. The first FF means solid; the rest is red, green and blue. */
val MarkerColor = Color(0xFFF26411)

// The top line of the panel is kept low, to leave more room for the list above it.
private val TopLineHeight = 40.dp

/** Where the song is, shared by the time and the seek bar so they always agree. */
class SeekState(startMs: Long) {
    var positionMs by mutableLongStateOf(startMs)

    /** Set only while a finger is on the bar, so the moving song does not fight the finger. */
    var draggedMs by mutableStateOf<Float?>(null)

    val shownMs: Long get() = draggedMs?.toLong() ?: positionMs
}

/**
 * Keeps track of where the song is. Checks a few times a second, but only while music plays and the
 * app can be seen ("STARTED" is Android's word for that). Otherwise once is enough, until something
 * in the brackets of LaunchedEffect changes, which runs this again. That saves battery.
 */
@Composable
fun rememberSeekState(state: PlayerState, player: PlayerViewModel): SeekState {
    val seek = remember(state.songId) { SeekState(player.positionMs()) }
    val jumps by player.jumps.collectAsState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(seek, lifecycle, state.isPlaying, jumps) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            seek.positionMs = player.positionMs()
            while (state.isPlaying) {
                delay(250)
                seek.positionMs = player.positionMs()
            }
        }
    }
    return seek
}

@Composable
fun PlayerPanel(
    state: PlayerState,
    player: PlayerViewModel,
    skipTimes: SkipTimes,
    onShowSong: () -> Unit,
) {
    val undoState by player.undoState.collectAsState()
    val seek = rememberSeekState(state, player)
    val showLabel = stringResource(R.string.show_in_list)
    // The touch code below keeps running, so make sure it always calls the latest version.
    val showSong by rememberUpdatedState(onShowSong)
    // The same background as the list. The playback bar is the line between the two.
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
            SeekBar(state, player, seek)
            // The extra space at the bottom keeps our buttons away from the phone's own.
            Column(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier
                            .weight(1f)
                            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { showSong() }) }
                            // Screen readers use double tap for everything, so tell them directly.
                            .semantics(mergeDescendants = true) {
                                onClick(showLabel) {
                                    showSong()
                                    true
                                }
                            }
                            .padding(horizontal = 4.dp),
                    ) {
                        Text(
                            state.title,
                            modifier = Modifier.padding(vertical = 3.dp),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                state.artist.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            SongTime(seek, state.durationMs)
                        }
                    }
                    undoState?.let { UndoButton(it, player::undo) }
                    RepeatButton(state.repeatMode, player::changeRepeat)
                }
                PlayerButtons(state, player, skipTimes)
            }
        }
    }
}

/** The position and the length, such as "1:24 / 3:05". Separate, so only this redraws often. */
@Composable
private fun SongTime(seek: SeekState, durationMs: Long) {
    Text(
        "${formatDuration(seek.shownMs)} / ${formatDuration(durationMs)}",
        style = MaterialTheme.typography.bodySmall,
        maxLines = 1,
        softWrap = false,
    )
}

/** The size and touch behavior of the two buttons beside the song name. */
@Composable
private fun Modifier.smallButton(onClick: () -> Unit): Modifier {
    val touches = remember { MutableInteractionSource() }
    return size(width = 48.dp, height = TopLineHeight)
        .pressOutline(touches)
        .clip(ButtonShape)
        .clickable(
            interactionSource = touches,
            indication = LocalIndication.current,
            role = Role.Button,
            onClick = onClick,
        )
}

/**
 * Goes back one song change. Shows the seconds left to use it and, when there are several
 * changes to undo, how many.
 */
@Composable
private fun UndoButton(state: UndoState, onClick: () -> Unit) {
    // A standard icon button is a small circle, which would cut off the number.
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.smallButton(onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.ic_undo),
                stringResource(R.string.undo),
                tint = MarkerColor,
                modifier = Modifier.size(24.dp),
            )
            if (state.steps > 1) {
                Text(
                    "${state.steps}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
        Text(
            "${state.secondsLeft}s",
            style = MaterialTheme.typography.labelMedium,
            color = MarkerColor,
            maxLines = 1,
            softWrap = false,
            // Otherwise screen readers would keep reading out the countdown.
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Dim when off, bright when repeating the list, and marked "1" when repeating one song. */
@Composable
private fun RepeatButton(mode: Int, onClick: () -> Unit) {
    val isOff = mode == Player.REPEAT_MODE_OFF
    val isOne = mode == Player.REPEAT_MODE_ONE
    val label = when {
        isOff -> R.string.repeat_off
        isOne -> R.string.repeat_one
        else -> R.string.repeat_all
    }
    // Built by hand like the undo button, as a standard one is taller than this line.
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.smallButton(onClick),
    ) {
        Icon(
            painterResource(if (isOne) R.drawable.ic_repeat_one else R.drawable.ic_repeat),
            stringResource(label),
            tint =
                if (isOff) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * The playback bar. [hasLine] adds the line on top that separates it from the list above.
 * [border] is the color of a thin line around the bar, if it should have one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeekBar(
    state: PlayerState,
    player: PlayerViewModel,
    seek: SeekState,
    modifier: Modifier = Modifier,
    thickness: Dp = 10.dp,
    marker: DpSize = DpSize(6.dp, 20.dp),
    border: Color? = null,
    hasLine: Boolean = true,
) {
    val shown = seek.shownMs
    // How much of the song has played, from 0 to 1.
    val fraction =
        if (state.durationMs > 0) (shown.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    val playedColor = MaterialTheme.colorScheme.playerBlue
    val remainingColor = MaterialTheme.colorScheme.playerBarRest
    val lineColor = DividerDefaults.color
    val seekLabel = stringResource(R.string.song_position)
    Slider(
        value = shown.toFloat().coerceIn(0f, state.durationMs.toFloat()),
        onValueChange = { seek.draggedMs = it },
        onValueChangeFinished = {
            seek.draggedMs?.let {
                player.seekTo(it.toLong())
                seek.positionMs = it.toLong()
            }
            seek.draggedMs = null
        },
        valueRange = 0f..state.durationMs.coerceAtLeast(1).toFloat(),
        enabled = state.durationMs > 0,
        // Taller than the bar itself, so it is still easy to grab.
        modifier = modifier.height(28.dp).semantics { contentDescription = seekLabel },
        // We draw the bar and marker ourselves. The light part ends exactly under the middle
        // of the marker, because both are placed using the same position.
        thumb = {
            Box(Modifier.size(marker).background(MarkerColor))
        },
        track = {
            Canvas(Modifier.fillMaxWidth().height(thickness)) {
                // The slider leaves room for half a marker at each end. Draw over that room too,
                // so the bar reaches both edges of the screen.
                val room = marker.width.toPx() / 2
                val start = Offset(-room, 0f)
                val whole = Size(size.width + 2 * room, size.height)
                drawRect(remainingColor, start, whole)
                drawRect(playedColor, start, Size(size.width * fraction + room, size.height))
                if (border != null) {
                    // A line is drawn half on each side of its path, so move it in to stay inside.
                    val line = 1.dp.toPx()
                    drawRect(
                        border,
                        start + Offset(line / 2, line / 2),
                        Size(whole.width - line, whole.height - line),
                        style = Stroke(line),
                    )
                }
                // A line resting on top of the marker, the same as the one under the pinned folder.
                if (hasLine) {
                    val line = DividerDefaults.Thickness.toPx()
                    val top = (size.height - marker.height.toPx()) / 2 - line
                    drawRect(lineColor, Offset(-room, top), Size(size.width + 2 * room, line))
                }
            }
        },
    )
}

// Shared by the buttons in the player row, so they always match.
private val ButtonHeight = 64.dp
private val ButtonShape = RoundedCornerShape(8.dp)

/** Previous and next match the skip buttons, and fade when there is no song to go to. */
@Composable
private fun arrowColors() = IconButtonDefaults.iconButtonColors(
    contentColor = MaterialTheme.colorScheme.playerArrows,
    disabledContentColor = MaterialTheme.colorScheme.playerArrows.copy(alpha = 0.38f),
)

/** How long a button still looks pressed after the finger lifts, and how long it then fades. */
private const val PRESS_HOLD_MS = 150L
private const val PRESS_FADE_MS = 150

/**
 * How pressed a button looks: 1 while a finger is on it, and back to 0 afterwards. [touches] tells us
 * about presses, so the button must be given the same one.
 *
 * A quick tap would be over before it could be seen, so the button keeps its pressed look for a
 * moment. A fade alone is not enough, because there is none on phones with animations turned off.
 */
@Composable
fun rememberPressStrength(touches: InteractionSource): State<Float> {
    val strength = remember { Animatable(0f) }
    LaunchedEffect(touches) {
        // "collectLatest" drops an unfinished fade when the next press comes.
        touches.interactions.collectLatest {
            when (it) {
                is PressInteraction.Press -> strength.snapTo(1f)
                is PressInteraction.Release -> {
                    strength.snapTo(1f)
                    delay(PRESS_HOLD_MS)
                    strength.animateTo(0f, tween(PRESS_FADE_MS))
                }
                // The finger slid away, so the button was not used.
                is PressInteraction.Cancel -> strength.animateTo(0f, tween(PRESS_FADE_MS))
            }
        }
    }
    return strength.asState()
}

/**
 * A thin orange outline while a button is pressed. [touches] must be the button's own, and [corner]
 * is how round the button is.
 */
@Composable
fun Modifier.pressOutline(touches: InteractionSource, corner: Dp = 8.dp): Modifier {
    val strength = rememberPressStrength(touches)
    return drawWithContent {
        drawContent()
        if (strength.value > 0f) {
            val line = 1.5.dp.toPx()
            // Drawn just inside the edge, so none of the line is cut off.
            drawRoundRect(
                color = MarkerColor,
                topLeft = Offset(line / 2, line / 2),
                size = Size(size.width - line, size.height - line),
                cornerRadius = CornerRadius(corner.toPx()),
                style = Stroke(line),
                alpha = strength.value,
            )
        }
    }
}

/** Two taps on a skip button within this time count as a double tap. */
private const val DOUBLE_TAP_MS = 350L

@Composable
private fun PlayerButtons(state: PlayerState, player: PlayerViewModel, skipTimes: SkipTimes) {
    val playTouches = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongButton(R.drawable.ic_previous, R.string.previous_song, state.hasPrevious, player::previous)
        SkipButton(isBack = true, state.songId, skipTimes, player::skipBy, Modifier.weight(1f))
        // The one button with a background, because it is used the most.
        FilledIconButton(
            onClick = player::playOrPause,
            shape = ButtonShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.playerBlue,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            interactionSource = playTouches,
            modifier = Modifier
                .size(ButtonHeight)
                .pressOutline(playTouches)
                .shadow(6.dp, ButtonShape),
        ) {
            Icon(
                painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                Modifier.size(44.dp),
            )
        }
        SkipButton(isBack = false, state.songId, skipTimes, player::skipBy, Modifier.weight(1f))
        SongButton(R.drawable.ic_next, R.string.next_song, state.hasNext, player::next)
    }
}

/** Goes to the previous or next song. */
@Composable
private fun SongButton(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    isEnabled: Boolean,
    onClick: () -> Unit,
) {
    val touches = remember { MutableInteractionSource() }
    IconButton(
        onClick = onClick,
        enabled = isEnabled,
        colors = arrowColors(),
        interactionSource = touches,
        shape = ButtonShape,
        modifier = Modifier.size(width = 52.dp, height = ButtonHeight).pressOutline(touches),
    ) { Icon(painterResource(icon), stringResource(label), Modifier.size(44.dp)) }
}

/**
 * Skips by the short time for one tap and the long time for two.
 *
 * The first tap skips at once, instead of waiting to see if another one follows. A second tap
 * then adds only the difference, so that together they make exactly the long time.
 */
@Composable
private fun SkipButton(
    isBack: Boolean,
    songId: Long,
    times: SkipTimes,
    onSkip: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val direction = if (isBack) -1_000L else 1_000L
    val resources = LocalResources.current
    val spoken = if (isBack) R.string.skip_back else R.string.skip_forward
    val shortName = stringResource(spoken, resources.skipName(times.short))
    val longName = stringResource(spoken, resources.skipName(times.long))
    // When the first tap was, or 0. Starts again for each song, in case a skip ends the old one.
    var firstTapAt by remember(songId) { mutableLongStateOf(0) }

    val touches = remember { MutableInteractionSource() }
    IconButton(
        interactionSource = touches,
        shape = ButtonShape,
        onClick = {
            val now = SystemClock.uptimeMillis()
            if (now - firstTapAt < DOUBLE_TAP_MS) {
                onSkip((times.long - times.short) * direction)
                firstTapAt = 0
            } else {
                onSkip(times.short * direction)
                firstTapAt = now
            }
        },
        // Screen readers use double taps themselves, so offer the long skip in their own menu.
        modifier = modifier.height(ButtonHeight).pressOutline(touches).semantics {
            customActions = listOf(
                CustomAccessibilityAction(longName) {
                    onSkip(times.long * direction)
                    true
                }
            )
        },
    ) {
        Icon(
            painterResource(R.drawable.ic_fast_forward),
            shortName,
            tint = MaterialTheme.colorScheme.playerArrows,
            // The icon is drawn pointing right, so turn it around for going back.
            modifier = Modifier.size(44.dp).rotate(if (isBack) 180f else 0f),
        )
    }
}
