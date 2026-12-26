package com.radmusicplayer

/*
 * Starts music by itself: when the app opens, and when Bluetooth headphones, speakers or a car
 * connect. Each can be turned off in Settings. CarConnection.kt does the same for Android Auto.
 */

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothLeAudio
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.content.edit
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

/** The user's choices. [skippedDevices] holds the Bluetooth addresses that were unticked. */
data class AutoPlaySettings(
    val onOpen: Boolean = true,
    val onBluetooth: Boolean = false,
    val onCar: Boolean = true,
    val skippedDevices: Set<String> = emptySet(),
) {
    fun allows(deviceAddress: String) = onBluetooth && deviceAddress !in skippedDevices
}

private const val KEY_ON_OPEN = "play_on_open"
private const val KEY_ON_BLUETOOTH = "play_on_bluetooth"
private const val KEY_ON_CAR = "play_on_car"
private const val KEY_SKIPPED = "bluetooth_skipped"

fun SharedPreferences.loadAutoPlay(): AutoPlaySettings {
    val standard = AutoPlaySettings()
    return AutoPlaySettings(
        onOpen = getBoolean(KEY_ON_OPEN, standard.onOpen),
        onBluetooth = getBoolean(KEY_ON_BLUETOOTH, standard.onBluetooth),
        onCar = getBoolean(KEY_ON_CAR, standard.onCar),
        skippedDevices = getStringSet(KEY_SKIPPED, null).orEmpty().toSet(),
    )
}

fun SharedPreferences.saveAutoPlay(choices: AutoPlaySettings) = edit {
    putBoolean(KEY_ON_OPEN, choices.onOpen)
    putBoolean(KEY_ON_BLUETOOTH, choices.onBluetooth)
    putBoolean(KEY_ON_CAR, choices.onCar)
    putStringSet(KEY_SKIPPED, choices.skippedDevices)
}

fun Context.isAllowed(permission: String): Boolean =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

/** A Bluetooth device that has been paired with this phone. */
data class PairedDevice(val address: String, val name: String)

/** Paired headphones, speakers and cars, or an empty list without Bluetooth access. */
fun Context.pairedAudioDevices(): List<PairedDevice> {
    // Written out in full, because Android's code checker does not look inside isAllowed.
    if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) !=
        PackageManager.PERMISSION_GRANTED
    ) return emptyList()
    val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return adapter.bondedDevices.orEmpty()
        .filter {
            it.bluetoothClass?.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
        }
        .map { PairedDevice(it.address, it.name ?: it.address) }
        .sortedBy { it.name.lowercase() }
}

/** Continues the current song. Does nothing if music is playing or there is nothing to play. */
fun Player.resumeIfPaused() {
    if (isPlaying || mediaItemCount == 0 || playbackState == Player.STATE_ENDED) return
    if (playbackState == Player.STATE_IDLE) prepare()
    play()
}

// Bluetooth has two ways to carry music: A2DP, and the newer LE Audio.
private val CONNECTION_MESSAGES = setOf(
    BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
    BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED,
)
private val BLUETOOTH_OUTPUTS = setOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
)

/** Whether Bluetooth headphones, a speaker or a car can play sound right now. */
fun AudioManager.hasBluetoothOutput(): Boolean =
    getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in BLUETOOTH_OUTPUTS }

/** A connection of LE Audio headphones: which one, and when, in milliseconds since startup. */
data class EarbudConnection(val address: String, val atMs: Long)

/** How long the other earbud of a pair may take to follow the first. */
private const val SECOND_EARBUD_MS = 2 * 60_000L

/**
 * With LE Audio, the left and right earbud can each report a connection. The second must not
 * start music again that was paused after the first. The same earbud reconnecting is different:
 * it was out of reach, so music should carry on.
 */
fun isSecondEarbud(first: EarbudConnection?, next: EarbudConnection): Boolean = first != null &&
    first.address != next.address && next.atMs - first.atMs in 0..SECOND_EARBUD_MS

/**
 * Android wakes this up when a Bluetooth audio device connects, even if the app is closed.
 * It is listed in AndroidManifest.xml, which is how Android knows about it.
 */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in CONNECTION_MESSAGES) return
        val state = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)
        if (state != BluetoothProfile.STATE_CONNECTED) return
        val device = intent.getParcelableExtra(
            BluetoothDevice.EXTRA_DEVICE,
            BluetoothDevice::class.java,
        ) ?: return
        val app = context.applicationContext
        if (!app.settingsFile().loadAutoPlay().allows(device.address)) return
        if (!app.isAllowed(Manifest.permission.READ_MEDIA_AUDIO)) return
        if (intent.action == BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED) {
            val next = EarbudConnection(device.address, SystemClock.elapsedRealtime())
            if (isSecondEarbud(firstEarbud, next)) return
            firstEarbud = next
        }

        // onReceive must return at once. goAsync gives us a few more seconds to work.
        val unfinished = goAsync()
        MainScope().launch {
            try {
                withTimeoutOrNull(9_000) { resumeOverBluetooth(app) }
            } finally {
                unfinished.finish()
            }
        }
    }

    private suspend fun resumeOverBluetooth(app: Context) {
        val audio = app.getSystemService(AudioManager::class.java)
        // Wait until sound really goes to the device, or it would burst out of the phone.
        while (!audio.hasBluetoothOutput()) delay(200)
        delay(500)
        // Leave another app's music or podcast alone.
        if (audio.isMusicActive) return

        val player = app.connectToPlayer() ?: return
        try {
            if (player.mediaItemCount == 0) return
            player.resumeIfPaused()
            // Stay connected until the service is playing and can look after itself.
            while (!player.isPlaying) delay(100)
        } finally {
            player.release()
        }
    }

    private companion object {
        // Android makes a new receiver for each message, so this is shared between them.
        var firstEarbud: EarbudConnection? = null
    }
}

/** Connects to PlaybackService, starting it if needed. "suspend" means it waits without freezing. */
private suspend fun Context.connectToPlayer(): MediaController? {
    val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
    val connecting = MediaController.Builder(this, token).buildAsync()
    return suspendCancellableCoroutine { waiting ->
        connecting.addListener({
            val player = try {
                if (connecting.isCancelled) null else connecting.get()
            } catch (_: ExecutionException) {
                null
            }
            if (waiting.isActive) waiting.resume(player)
        }, mainExecutor)
        waiting.invokeOnCancellation { MediaController.releaseFuture(connecting) }
    }
}
