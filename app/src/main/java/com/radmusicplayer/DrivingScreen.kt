package com.radmusicplayer

/*
 * The driving screen: the current song and a few very large buttons that are easy to hit without
 * looking for long. The phone's screen stays on while it is open.
 * It opens by itself while music goes to a Bluetooth device, and closes when that disconnects.
 */

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.util.Log
import android.util.Size
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlin.math.absoluteValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

// Nearly square corners, shared by the buttons and the cover art.
private val DrivingCorner = 2.dp
private val DrivingShape = RoundedCornerShape(DrivingCorner)
private val CoverSize = 112.dp

/** How much further in the song sits than the buttons. */
private val SongIndent = 7.dp

/** Between buttons, in every direction. */
private val Gap = 9.45.dp

/** Above and below the playback bar. */
private val BarGap = 13.65.dp
private val BarThickness = 21.dp

/** How thick the line around the buttons and the cover is. */
private val BorderWidth = 1.dp

/** How much of the screen a slow swipe must cover to switch. A quick flick needs less. */
private const val SWIPE_SHARE = 0.25f

/** How far a screen fades and shrinks by the time it has slid out of view. */
private const val SWIPE_FADE = 0.6f
private const val SWIPE_SHRINK = 0.08f

// How tall the upper rows are, compared with the square skip buttons. The play button gets lower on
// a short screen, but squares are given up before it goes below the minimum.
private const val PLAY_HEIGHT = 3.29f
private const val PLAY_HEIGHT_MIN = 1.5f
private const val PLAY_HEIGHT_SIDEWAYS = 2.4f
private const val SONG_HEIGHT = 1.6f
private val ShadowOffset = 3.dp

/**
 * Whether sound can go to a Bluetooth device right now. Changes by itself as devices come and go,
 * and needs no permission, because it asks about sound outputs instead of about Bluetooth.
 * [onDisconnected] runs when the last one goes, also while the app is in the background.
 */
@Composable
fun rememberBluetoothConnected(onDisconnected: () -> Unit): Boolean {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    var isConnected by remember(audio) { mutableStateOf(audio.hasBluetoothOutput()) }
    val disconnected by rememberUpdatedState(onDisconnected)
    // Runs when this first appears, and "onDispose" tidies up when it goes away.
    DisposableEffect(audio) {
        fun update() {
            val wasConnected = isConnected
            isConnected = audio.hasBluetoothOutput()
            if (wasConnected && !isConnected) disconnected()
        }
        val listener = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = update()
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = update()
        }
        audio.registerAudioDeviceCallback(listener, null)
        onDispose { audio.unregisterAudioDeviceCallback(listener) }
    }
    return isConnected
}

/**
 * Holds the main screen and the driving screen side by side, with the driving screen on the right.
 * They follow the finger during a swipe, and fade and shrink a little as they leave.
 *
 * [isDriving] says which should show. When a swipe ends on the other one, [onSwiped] is told, and
 * should change it. [canSwipe] turns swiping off, for example while there is no song.
 */
@Composable
fun DrivingPager(
    isDriving: Boolean,
    canSwipe: Boolean,
    onSwiped: (toDriving: Boolean) -> Unit,
    content: @Composable (isDriving: Boolean) -> Unit,
) {
    val pager = rememberPagerState(initialPage = if (isDriving) 1 else 0) { 2 }
    val wanted by rememberUpdatedState(isDriving)
    val swiped by rememberUpdatedState(onSwiped)
    // When something else changes the screen, such as Bluetooth or the back button, slide there.
    LaunchedEffect(isDriving) { pager.animateScrollToPage(if (isDriving) 1 else 0) }
    // Whenever the movement stops, check where it ended. "drop" skips the state at the start.
    LaunchedEffect(pager) {
        snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage == 1 }
            .drop(1)
            .filterNotNull()
            .collect { if (it != wanted) swiped(it) }
    }
    // Lists, buttons and the playback bar get each touch first, and keep what they use.
    HorizontalPager(
        state = pager,
        userScrollEnabled = canSwipe,
        flingBehavior = PagerDefaults.flingBehavior(pager, snapPositionalThreshold = SWIPE_SHARE),
    ) { page ->
        Box(
            Modifier.graphicsLayer {
                // 0 when fully in view, and 1 when completely out of it.
                val away = pager.getOffsetDistanceInPages(page).absoluteValue.coerceAtMost(1f)
                alpha = 1 - SWIPE_FADE * away
                scaleX = 1 - SWIPE_SHRINK * away
                scaleY = scaleX
            },
        ) { content(page == 1) }
    }
}

/**
 * The [topBar], the current song with a playback bar, and three rows of buttons: play or pause, the
 * previous and next song, and the long and short skips. Sideways, the song sits left of the buttons.
 */
@Composable
fun DrivingScreen(
    state: PlayerState,
    player: PlayerViewModel,
    skipTimes: SkipTimes,
    topBar: @Composable () -> Unit,
) {
    KeepScreenOn()
    Scaffold(topBar = topBar) { room ->
        BoxWithConstraints(
            Modifier.fillMaxSize().padding(room).padding(horizontal = 12.dp).padding(bottom = 12.dp),
        ) {
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(
                        Modifier.weight(2f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        // The cover gets the height that the text and playback bar leave over.
                        Cover(state.songId, Modifier.padding(start = SongIndent).weight(1f).aspectRatio(1f))
                        SongText(state, titleLines = 1, Modifier.padding(start = SongIndent))
                        Playback(state, player)
                    }
                    Box(Modifier.weight(3f)) { DrivingButtons(state, player, skipTimes) }
                }
            } else {
                // Everything sits close together at the top, and free height is left at the bottom.
                Column {
                    Row(
                        Modifier.padding(start = SongIndent),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(state.songId, Modifier.size(CoverSize))
                        SongText(state, titleLines = 2, Modifier.weight(1f))
                    }
                    // Brings its own space above and below.
                    Playback(state, player)
                    DrivingButtons(state, player, skipTimes)
                }
            }
        }
    }
}

/** Stops the phone's screen from turning off for as long as this is shown. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

/** The song's name, artist and album. Lines without anything to show are left out. */
@Composable
private fun SongText(state: PlayerState, titleLines: Int, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            state.title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
        // Sideways there is room for only one more line.
        val details = listOfNotNull(state.artist, state.album).filter { it.isNotBlank() }.distinct()
        val lines = if (titleLines > 1) details else listOf(details.joinToString(" • "))
        for (line in lines) {
            Text(
                line,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A thick playback bar, with the time so far and the song's length inside its two ends. */
@Composable
private fun Playback(state: PlayerState, player: PlayerViewModel) {
    val seek = rememberSeekState(state, player)
    // "tnum" makes all digits equally wide, so the time does not wobble as it counts up.
    val style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
    // As far in as the play button's border, so the bar's ends meet the inside of that border.
    Box(Modifier.padding(horizontal = BorderWidth), contentAlignment = Alignment.Center) {
        SeekBar(
            state,
            player,
            seek,
            // The gaps above and below belong to the bar too, so it is easy to grab.
            Modifier.height(BarThickness + BarGap * 2),
            thickness = BarThickness,
            marker = DpSize(6.dp, 25.dp),
            border = MaterialTheme.colorScheme.outlineVariant,
            hasLine = false,
        )
        // Drawn on top, but plain text ignores touches, so they all reach the bar underneath.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatDuration(seek.shownMs), style = style, maxLines = 1)
            Text(formatDuration(state.durationMs), style = style, maxLines = 1)
        }
    }
}

/** A square with the song's cover art, or a music note if it has none. */
@Composable
private fun Cover(songId: Long, modifier: Modifier) {
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { CoverSize.roundToPx() * 3 / 2 }
    var cover by remember(songId) { mutableStateOf<ImageBitmap?>(null) }
    // Until we know, the square stays empty. Otherwise the note would flash before each cover.
    var hasNone by remember(songId) { mutableStateOf(false) }
    LaunchedEffect(songId) {
        // Reading a file can be slow, so do it away from the thread that draws the screen.
        cover = withContext(Dispatchers.IO) {
            try {
                // Android finds the picture inside the file, or beside it in the folder.
                context.contentResolver
                    .loadThumbnail(songAddress(songId), Size(pixels, pixels), null)
                    .asImageBitmap()
            } catch (_: IOException) {
                null // No cover art.
            } catch (problem: RuntimeException) {
                // Another part of Android makes the picture. Its problems must not close this app.
                Log.w("DrivingScreen", "Could not load the cover", problem)
                null
            }
        }
        hasNone = cover == null
    }
    Box(
        modifier
            .clip(DrivingShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(drivingBorder(), DrivingShape),
        contentAlignment = Alignment.Center,
    ) {
        // Both are only decoration, so screen readers can skip them.
        cover?.let {
            Image(it, contentDescription = null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (hasNone) {
            Icon(
                painterResource(R.drawable.ic_music_note),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.playerArrows.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxSize(0.5f),
            )
        }
    }
}

@Composable
private fun DrivingButtons(
    state: PlayerState,
    player: PlayerViewModel,
    skipTimes: SkipTimes,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Four buttons and the three gaps between them fill the width.
        val square = (maxWidth - Gap * 3) / 4
        val roomForPlay = (maxHeight - Gap * 2) / square - SONG_HEIGHT - 1
        val fits = roomForPlay >= PLAY_HEIGHT_MIN
        val playHeight = if (fits) minOf(PLAY_HEIGHT, roomForPlay) else PLAY_HEIGHT_SIDEWAYS
        Column(verticalArrangement = Arrangement.spacedBy(Gap)) {
            // Sideways there is not enough height for squares, so the rows share what there is.
            fun rowHeight(size: Float) =
                if (fits) Modifier.height(square * size) else Modifier.weight(size)
            ButtonRow(rowHeight(playHeight)) {
                DrivingButton(
                    icon = if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    name = stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                    iconSize = 128.dp,
                    onClick = player::playOrPause,
                )
            }
            ButtonRow(rowHeight(SONG_HEIGHT)) {
                DrivingButton(
                    icon = R.drawable.ic_previous,
                    name = stringResource(R.string.previous_song),
                    isEnabled = state.hasPrevious,
                    onClick = player::previous,
                )
                DrivingButton(
                    icon = R.drawable.ic_next,
                    name = stringResource(R.string.next_song),
                    isEnabled = state.hasNext,
                    onClick = player::next,
                )
            }
            ButtonRow(rowHeight(1f)) {
                // In the order they move through the song: far back, back, forward, far forward.
                DrivingSkip(-skipTimes.long, isLong = true, player)
                DrivingSkip(-skipTimes.short, isLong = false, player)
                DrivingSkip(skipTimes.short, isLong = false, player)
                DrivingSkip(skipTimes.long, isLong = true, player)
            }
        }
    }
}

@Composable
private fun ButtonRow(modifier: Modifier, buttons: @Composable RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Gap),
        content = buttons,
    )
}

/** Skips by this many [seconds], or back if negative. A double arrow marks the long skips. */
@Composable
private fun RowScope.DrivingSkip(seconds: Int, isLong: Boolean, player: PlayerViewModel) {
    val isBack = seconds < 0
    val length = if (isBack) -seconds else seconds
    DrivingButton(
        icon = if (isLong) R.drawable.ic_fast_forward else R.drawable.ic_chevron,
        name = stringResource(
            if (isBack) R.string.skip_back else R.string.skip_forward,
            LocalResources.current.skipName(length),
        ),
        // The icons point right, so turn them around for going back.
        rotation = if (isBack) 180f else 0f,
        iconSize = 36.dp,
        label = shortSkipName(length),
        onClick = { player.skipBy(seconds * 1_000L) },
    )
}

/** The thin line around each button and the cover. */
@Composable
private fun drivingBorder() = BorderStroke(BorderWidth, MaterialTheme.colorScheme.outlineVariant)

/**
 * Fills its share of the row, so the whole area can be pressed. It turns blue while pressed.
 * [name] is for screen readers.
 */
@Composable
private fun RowScope.DrivingButton(
    @DrawableRes icon: Int,
    name: String,
    onClick: () -> Unit,
    isEnabled: Boolean = true,
    iconSize: Dp = 72.dp,
    rotation: Float = 0f,
    label: String? = null,
) {
    val touches = remember { MutableInteractionSource() }
    val pressed by rememberPressStrength(touches)
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(
        onClick = onClick,
        enabled = isEnabled,
        shape = DrivingShape,
        colors = ButtonDefaults.filledTonalButtonColors(
            // "lerp" mixes two colors: 0 is the first one and 1 the second.
            containerColor = lerp(colors.surfaceContainer, colors.playerBlue, pressed),
            contentColor = colors.drivingIcons,
        ),
        border = drivingBorder(),
        contentPadding = PaddingValues(4.dp),
        interactionSource = touches,
        modifier = Modifier.weight(1f).fillMaxHeight().pressOutline(touches, DrivingCorner),
    ) {
        // Two pieces, placed differently below depending on the space there is.
        val picture: @Composable () -> Unit = {
            // Shrinks if the button is lower than the icon.
            Box(Modifier.size(iconSize)) {
                // A crisp drop shadow: the same icon in black, slightly lower and to the right.
                if (isEnabled) {
                    Icon(
                        painterResource(icon),
                        contentDescription = null,
                        tint = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxSize()
                            .offset(ShadowOffset, ShadowOffset)
                            .rotate(rotation),
                    )
                }
                Icon(painterResource(icon), name, Modifier.fillMaxSize().rotate(rotation))
            }
        }
        val text: @Composable () -> Unit = {
            if (label != null) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    // The icon's name already says this.
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            if (label != null && maxHeight < iconSize + 28.dp) {
                // The phone is sideways, so there is more room beside the icon than below it.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    picture()
                    text()
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    picture()
                    text()
                }
            }
        }
    }
}
