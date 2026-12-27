package com.radmusicplayer

/*
 * Decides when the driving screen shows. This is plain logic, tested in DrivingModeTest.kt.
 * DrivingScreen.kt draws the screen, and MainActivity.kt switches to it.
 */

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/**
 * The driving screen shows while Bluetooth audio or Android Auto is connected. Going back leaves it
 * until the next connection. The user can also open it at any time, by sliding left.
 *
 * Nothing in here changes. Each function returns a new version instead, with the change made.
 */
data class DrivingMode(
    val bluetooth: Boolean = false,
    val car: Boolean = false,
    /** The user opened the screen. */
    val wasOpened: Boolean = false,
    /** The user closed the screen, so it must not come back by itself during this connection. */
    val wasLeft: Boolean = false,
) {
    val isConnected: Boolean get() = bluetooth || car
    val isShowing: Boolean get() = wasOpened || isConnected && !wasLeft

    fun withBluetooth(isOn: Boolean) = copy(bluetooth = isOn).endedIfAlone()

    /** Android Auto starting is always a new drive, even if headphones were connected before. */
    fun withCar(isOn: Boolean) =
        copy(car = isOn, wasLeft = wasLeft && !(isOn && !car)).endedIfAlone()

    fun opened() = copy(wasOpened = true)

    fun left() = copy(wasOpened = false, wasLeft = isConnected)

    /**
     * Starts afresh once nothing is connected anymore. While one of the two still is, the user's
     * choice stands, or the screen would come back after they closed it.
     */
    private fun DrivingMode.endedIfAlone(): DrivingMode {
        val hasEnded = this@DrivingMode.isConnected && !isConnected
        return if (hasEnded) DrivingMode() else this
    }

    companion object {
        /** Keeps this when the phone is rotated. */
        val Saver: Saver<DrivingMode, Any> = listSaver(
            save = { listOf(it.bluetooth, it.car, it.wasOpened, it.wasLeft) },
            restore = { DrivingMode(it[0], it[1], it[2], it[3]) },
        )
    }
}
