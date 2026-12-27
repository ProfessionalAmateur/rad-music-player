package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class DrivingModeTest {
    private val nothing = DrivingMode()

    @Test
    fun `shows while bluetooth or a car is connected`() {
        assertEquals(false, nothing.isShowing)
        assertEquals(true, nothing.withBluetooth(true).isShowing)
        assertEquals(true, nothing.withCar(true).isShowing)
        assertEquals(true, nothing.withBluetooth(true).withCar(true).withCar(false).isShowing)
        assertEquals(false, nothing.withBluetooth(true).withBluetooth(false).isShowing)
    }

    @Test
    fun `stays closed when only one of two connections ends`() {
        val left = nothing.withBluetooth(true).withCar(true).left()
        assertEquals(false, left.isShowing)
        assertEquals(false, left.withCar(false).isShowing)
        assertEquals(false, left.withBluetooth(false).isShowing)
    }

    @Test
    fun `comes back with the next connection`() {
        val left = nothing.withBluetooth(true).left()
        assertEquals(true, left.withBluetooth(false).withBluetooth(true).isShowing)
        // Android Auto starting is a new drive.
        assertEquals(true, left.withCar(true).isShowing)
        // Being told again about the same car is not.
        assertEquals(false, nothing.withCar(true).left().withCar(true).isShowing)
    }

    @Test
    fun `the user can open and close it without a connection`() {
        assertEquals(true, nothing.opened().isShowing)
        assertEquals(nothing, nothing.opened().left())
        // Told that nothing is connected, which was already so.
        assertEquals(true, nothing.opened().withBluetooth(false).withCar(false).isShowing)
        assertEquals(false, nothing.withCar(true).opened().withCar(false).isShowing)
    }
}
