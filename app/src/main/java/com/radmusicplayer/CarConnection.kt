package com.radmusicplayer

/*
 * Notices when the phone connects to Android Auto: resumes the music, and tells the screen, which
 * then shows the driving buttons.
 *
 * Android Auto can contact the app when the phone is not in a car, so before playing anything we
 * ask it whether a car is really connected.
 */

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// These names are set by Google and are the same in every app that supports Android Auto.
private const val CONNECTION_CHANGED = "androidx.car.app.connection.action.CAR_CONNECTION_UPDATED"
private const val CONNECTION_ADDRESS = "content://androidx.car.app.connection"
private const val CONNECTION_STATE = "CarConnectionState"
private const val STATE_ANDROID_AUTO = 2

private const val KEY_LAST_IN_CAR = "last_in_car"

/** A car seen this recently means the player restarted during a drive, not that a new one began. */
private const val SAME_DRIVE_MS = 5 * 60_000L

/** [lastInCar] and [now] are clock times in milliseconds. The clock may have been changed. */
fun isSameDrive(lastInCar: Long, now: Long): Boolean = now - lastInCar in 0..SAME_DRIVE_MS

class CarConnection(
    private val context: Context,
    private val scope: CoroutineScope,
    private val player: Player,
) {
    private var waiting: Job? = null

    /** Resume once per drive. Otherwise music paused on purpose could start again. */
    private var resumed = false
    private var noting: Job? = null

    // Android may restart the player during a drive, which would forget "resumed". So the time is
    // also noted in a small file, where the restarted player can find it.
    private val notes = context.getSharedPreferences("car", Context.MODE_PRIVATE)

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            scope.launch {
                when (context.isCarConnected()) {
                    true -> resume()
                    false -> driveEnded()
                    null -> Unit // Unknown, so change nothing.
                }
            }
        }
    }

    fun start() = context.listenForCar(receiver)

    fun stop() = context.unregisterReceiver(receiver)

    /** Continues the last song once a car is connected, unless that is turned off in Settings. */
    fun resume() {
        if (resumed || waiting?.isActive == true) return
        waiting = scope.launch {
            // Android Auto may contact us slightly before it reports the connection.
            withTimeoutOrNull(20_000) { while (context.isCarConnected() != true) delay(500) } ?: return@launch
            val sameDrive = isSameDrive(notes.getLong(KEY_LAST_IN_CAR, 0), System.currentTimeMillis())
            noteWhileInCar()
            if (sameDrive) {
                resumed = true
                return@launch
            }
            // Give the sound a moment to move from the phone to the car.
            delay(1_000)
            resumed = true
            val audio = context.getSystemService(AudioManager::class.java)
            val wanted = context.settingsFile().loadAutoPlay().onCar &&
                context.isAllowed(Manifest.permission.READ_MEDIA_AUDIO)
            // Leave music alone if something is already playing.
            if (wanted && !audio.isMusicActive) player.resumeIfPaused()
        }
    }

    /** Keeps the note up to date until the drive ends. */
    private fun noteWhileInCar() {
        noting?.cancel()
        noting = scope.launch {
            while (true) {
                notes.edit { putLong(KEY_LAST_IN_CAR, System.currentTimeMillis()) }
                delay(60_000)
                if (context.isCarConnected() == false) driveEnded()
            }
        }
    }

    private fun driveEnded() {
        resumed = false
        notes.edit { remove(KEY_LAST_IN_CAR) }
        noting?.cancel()
    }
}

/** Calls [receiver] whenever a phone connects to a car or leaves it. */
private fun Context.listenForCar(receiver: BroadcastReceiver) {
    // Other apps could send this message too, so always check with isCarConnected() afterwards.
    registerReceiver(receiver, IntentFilter(CONNECTION_CHANGED), Context.RECEIVER_EXPORTED)
}

/** Whether a car is connected, or null if Android Auto could not tell us. */
private suspend fun Context.isCarConnected(): Boolean? = withContext(Dispatchers.IO) {
    try {
        val address = CONNECTION_ADDRESS.toUri()
        contentResolver.query(address, arrayOf(CONNECTION_STATE), null, null, null)
            ?.use { row ->
                val column = row.getColumnIndex(CONNECTION_STATE)
                column >= 0 && row.moveToFirst() && row.getInt(column) == STATE_ANDROID_AUTO
            } ?: false
    } catch (problem: RuntimeException) {
        // The answer comes from another app, so its problems must not close this one.
        Log.w("CarConnection", "Could not ask Android Auto", problem)
        null
    }
}

/**
 * Whether the phone is connected to Android Auto, for the screen. Changes by itself, and
 * [onChanged] runs each time it does, also while the app is in the background.
 */
@Composable
fun rememberCarConnected(onChanged: (isConnected: Boolean) -> Unit): Boolean {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val changed by rememberUpdatedState(onChanged)
    // Remembered when the phone is rotated, so that it does not look like a new connection.
    var isConnected by rememberSaveable { mutableStateOf(false) }

    fun check() = scope.launch {
        val now = context.isCarConnected() ?: return@launch // Unknown, so change nothing.
        if (now != isConnected) {
            isConnected = now
            changed(now)
        }
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                check()
            }
        }
        context.listenForCar(receiver)
        onDispose { context.unregisterReceiver(receiver) }
    }
    // Also check whenever the app is opened, for example when the drive began before that.
    LifecycleStartEffect(context) {
        check()
        onStopOrDispose { }
    }
    return isConnected
}
