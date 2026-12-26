package com.radmusicplayer

/*
 * The app's colors.
 *
 * Most come from the phone, which makes a matching set from its wallpaper. Here we adjust a few of
 * them. The numbers below are good ones to experiment with: 0 changes nothing, and 1 goes all
 * the way to the other color.
 */

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

/** How far the grey-blue areas move towards light blue: the pinned folder, windows and menus. */
private const val HIGHLIGHT_BOOST = 0.08f

/** How far the player's blue moves towards dark grey. */
private const val PLAYER_BLUE_DIM = 0.25f

/** How grey the four arrow buttons are. 0 keeps all the blue, 1 removes it. */
private const val ARROW_GREY = 0.8f

/** How much dark blue is in the play button and the played part of the bar. */
private const val PLAYER_DARK_BLUE = 0.6f

/** How grey they are, which makes the blue look muted. */
private const val PLAYER_GREY = 0.6f

/** How far the driving screen's icons move from white towards the grey of the arrow buttons. */
private const val DRIVING_ICON_DIM = 0.5f

/** How far song titles fade towards the background. */
private const val SONG_TITLE_DIM = 0.12f

/** The same for the smaller text: artist, album and length. More, so titles still stand out. */
private const val SONG_DETAILS_DIM = 0.2f

/** Uses the phone's own colors and follows its light or dark mode. */
@Composable
fun RadTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors =
        if (isSystemInDarkTheme()) dynamicDarkColorScheme(context).withBrighterHighlights()
        else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = colors, content = content)
}

// "lerp" is short for linear interpolation: it mixes two colors by the given amount.
private fun ColorScheme.withBrighterHighlights(): ColorScheme {
    fun Color.brighter() = lerp(this, primary, HIGHLIGHT_BOOST)
    return copy(
        surfaceContainer = surfaceContainer.brighter(), // The pinned folder.
        surfaceContainerHigh = surfaceContainerHigh.brighter(), // Windows, such as "New playlist".
        secondaryContainer = secondaryContainer.brighter(), // Menus and the unplayed part of the bar.
    )
}

/** For the four arrow buttons beside the play button. */
val ColorScheme.playerArrows: Color
    get() = lerp(primary, surfaceContainerHigh, PLAYER_BLUE_DIM).greyer(ARROW_GREY)

/** For the icons and text on the driving screen's buttons. Brighter than the arrows, to stay easy to see. */
val ColorScheme.drivingIcons: Color get() = lerp(onSurface, playerArrows, DRIVING_ICON_DIM)

/** For the part of the playback bar that has not played yet. Dark, so the played part stands out. */
val ColorScheme.playerBarRest: Color get() = lerp(surfaceContainerHigh, surface, 0.5f)

/** The muted dark blue of the play button, and of the played part of the bar. */
val ColorScheme.playerBlue: Color
    get() {
        val blue = lerp(primary, primaryContainer, PLAYER_DARK_BLUE)
        return lerp(blue, surfaceContainerHigh, PLAYER_BLUE_DIM).greyer(PLAYER_GREY)
    }

/** Mixes a color with a grey that looks equally bright, so only the tint gets weaker. */
private fun Color.greyer(amount: Float): Color {
    // Eyes see green as brightest and blue as darkest, so they do not count equally.
    val brightness = 0.299f * red + 0.587f * green + 0.114f * blue
    return lerp(this, Color(brightness, brightness, brightness), amount)
}

/** For song titles in lists. Folder names keep the brighter normal text color. */
val ColorScheme.songTitle: Color get() = lerp(onSurface, surface, SONG_TITLE_DIM)

/** For the artist, album and length of songs in lists. */
val ColorScheme.songDetails: Color get() = lerp(onSurfaceVariant, surface, SONG_DETAILS_DIM)
