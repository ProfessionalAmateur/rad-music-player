package com.radmusicplayer

/*
 * Stops the music after a while, for falling asleep to.
 *
 * The screens only say when to stop, by changing SleepTimer.goal. PlaybackService runs the timer
 * itself, so it keeps working while the phone is locked. SleepTimerDialog.kt draws the screen part.
 */

import android.content.SharedPreferences
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** The music gets quieter over the last 30 seconds. */
private const val FADE_MS = 30_000L

/** If the time passed longer ago than this, the phone was asleep and the moment is gone. */
private const val TOO_LATE_MS = 5_000L

/** When to stop. */
sealed interface SleepGoal {
    /** At a moment on the phone's "time since it was switched on" clock, which never jumps. */
    data class AtTime(val elapsedMs: Long) : SleepGoal

    /** After this many songs have played to the end, counting the current one. */
    data class AfterSongs(val left: Int) : SleepGoal
}

/** What the user picked last, offered again next time. */
data class SleepChoice(
    val bySongs: Boolean = false,
    val hours: Int = 0,
    val minutes: Int = 30,
    val songs: Int = 3,
) {
    val isValid: Boolean get() = bySongs || hours > 0 || minutes > 0

    fun toGoal(nowMs: Long): SleepGoal =
        if (bySongs) SleepGoal.AfterSongs(songs)
        else SleepGoal.AtTime(nowMs + (hours * 60 + minutes) * 60_000L)
}

/** How loud to play with this much time left, from 1 (normal) down to 0 (silent). */
fun fadeVolume(remainingMs: Long): Float = (remainingMs.toFloat() / FADE_MS).coerceIn(0f, 1f)

/** The time left in short form: "1h 5m", "28m" or "45s". Rounds up, so it never shows 0 early. */
fun sleepLabel(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0) + 999) / 1_000
    if (seconds < 60) return "${seconds}s"
    val minutes = (seconds + 59) / 60
    return if (minutes < 60) "${minutes}m" else "${minutes / 60}h ${minutes % 60}m"
}

@OptIn(UnstableApi::class)
class SleepTimer(private val player: ExoPlayer, private val scope: CoroutineScope) {
    private val songCounter = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Only songs that ended by themselves count. Skipping or picking a song does not.
            val ended = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
            val current = goal.value
            if (ended && current is SleepGoal.AfterSongs && current.left > 1) {
                goal.value = SleepGoal.AfterSongs(current.left - 1)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) finishSongs()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            // The list itself ran out before enough songs were played.
            if (playbackState == Player.STATE_ENDED) finishSongs()
        }

        private fun finishSongs() {
            if (goal.value is SleepGoal.AfterSongs) goal.value = null
        }
    }

    fun start() {
        player.addListener(songCounter)
        // "Latest" means a new goal, or turning the timer off, stops the work on the old one.
        scope.launch {
            goal.collectLatest { goal ->
                when (goal) {
                    is SleepGoal.AtTime -> stopAt(goal.elapsedMs)
                    // The player can stop exactly at the end of a song by itself.
                    is SleepGoal.AfterSongs -> player.pauseAtEndOfMediaItems = goal.left == 1
                    null -> player.pauseAtEndOfMediaItems = false
                }
            }
        }
    }

    fun stop() {
        player.removeListener(songCounter)
        goal.value = null
    }

    private suspend fun stopAt(endMs: Long) {
        player.pauseAtEndOfMediaItems = false
        try {
            while (true) {
                val left = endMs - SystemClock.elapsedRealtime()
                // While paused the phone may sleep, and this with it. Someone pressing play
                // hours later should not have their music stopped again.
                if (left < -TOO_LATE_MS) break
                if (left <= 0) {
                    player.pause()
                    delay(500) // Let the sound stop before the volume goes back up.
                    break
                }
                player.volume = fadeVolume(left)
                // Small steps while fading. Before that, there is little to do.
                delay(if (left <= FADE_MS) 100 else (left - FADE_MS).coerceAtMost(10_000))
            }
        } finally {
            // Also runs when the timer is changed or turned off halfway through the fade.
            player.volume = 1f
        }
        goal.compareAndSet(SleepGoal.AtTime(endMs), null)
    }

    companion object {
        /** When the music should stop, or null when the timer is off. */
        val goal = MutableStateFlow<SleepGoal?>(null)
    }
}

private const val KEY_BY_SONGS = "sleep_by_songs"
private const val KEY_HOURS = "sleep_hours"
private const val KEY_MINUTES = "sleep_minutes"
private const val KEY_SONGS = "sleep_songs"

fun SharedPreferences.loadSleepChoice(): SleepChoice {
    val usual = SleepChoice()
    return SleepChoice(
        bySongs = getBoolean(KEY_BY_SONGS, usual.bySongs),
        hours = getInt(KEY_HOURS, usual.hours),
        minutes = getInt(KEY_MINUTES, usual.minutes),
        songs = getInt(KEY_SONGS, usual.songs),
    )
}

fun SharedPreferences.saveSleepChoice(choice: SleepChoice) = edit {
    putBoolean(KEY_BY_SONGS, choice.bySongs)
    putInt(KEY_HOURS, choice.hours)
    putInt(KEY_MINUTES, choice.minutes)
    putInt(KEY_SONGS, choice.songs)
}
