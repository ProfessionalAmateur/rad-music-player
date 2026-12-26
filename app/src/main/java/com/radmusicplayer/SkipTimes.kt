package com.radmusicplayer

/*
 * The adjustable skip buttons: which amounts can be picked, and how they are saved and shown.
 */

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.core.content.edit

/** Skip lengths in seconds. */
data class SkipTimes(val short: Int = 10, val long: Int = 60)

val SHORT_SKIP_CHOICES = listOf(5, 10, 15, 20, 30, 45)
val LONG_SKIP_CHOICES = listOf(30, 60, 120, 180, 300, 600)

private const val KEY_SHORT = "short_skip_seconds"
private const val KEY_LONG = "long_skip_seconds"

/** The app's settings file, shared by the screens and the playback service. */
fun Context.settingsFile(): SharedPreferences =
    getSharedPreferences("settings", Context.MODE_PRIVATE)

/** Whether a change to this setting alters the skip buttons. null: everything was cleared. */
fun changesSkipButtons(key: String?): Boolean =
    key == null || key == KEY_SHORT || key == KEY_LONG

fun SharedPreferences.loadSkipTimes(): SkipTimes {
    val standard = SkipTimes()
    return SkipTimes(getInt(KEY_SHORT, standard.short), getInt(KEY_LONG, standard.long))
}

fun SharedPreferences.saveSkipTimes(times: SkipTimes) = edit {
    putInt(KEY_SHORT, times.short)
    putInt(KEY_LONG, times.long)
}

/** Full text for menus and screen readers: "10 seconds" or "2 minutes". */
fun Resources.skipName(seconds: Int): String =
    if (seconds % 60 == 0) getQuantityString(R.plurals.minutes, seconds / 60, seconds / 60)
    else getQuantityString(R.plurals.seconds, seconds, seconds)

/** Short text for a button: "10s" or "2m". */
fun shortSkipName(seconds: Int): String =
    if (seconds % 60 == 0) "${seconds / 60}m" else "${seconds}s"
