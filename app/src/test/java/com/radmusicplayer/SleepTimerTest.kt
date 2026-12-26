package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerTest {
    @Test
    fun `turns a choice into a moment or a number of songs`() {
        val time = SleepChoice(bySongs = false, hours = 1, minutes = 30, songs = 4)
        assertEquals(SleepGoal.AtTime(1_000 + 90 * 60_000L), time.toGoal(nowMs = 1_000))
        assertEquals(SleepGoal.AfterSongs(4), time.copy(bySongs = true).toGoal(nowMs = 1_000))
    }

    @Test
    fun `zero hours and zero minutes is not a timer`() {
        val nothing = SleepChoice(hours = 0, minutes = 0)
        assertEquals(false, nothing.isValid)
        assertEquals(true, nothing.copy(bySongs = true).isValid)
        assertEquals(true, nothing.copy(hours = 2).isValid)
    }

    @Test
    fun `fades only during the last 30 seconds`() {
        assertEquals(1f, fadeVolume(60_000), 0f)
        assertEquals(1f, fadeVolume(30_000), 0f)
        assertEquals(0.5f, fadeVolume(15_000), 0.001f)
        assertEquals(0f, fadeVolume(-1), 0f)
    }

    @Test
    fun `shows the time left`() {
        assertEquals("1h 30m", sleepLabel(90 * 60_000L))
        assertEquals("1h 0m", sleepLabel(60 * 60_000L - 500))
        assertEquals("30m", sleepLabel(30 * 60_000L - 1))
        assertEquals("2m", sleepLabel(61_000))
        assertEquals("1m", sleepLabel(60_000))
        assertEquals("59s", sleepLabel(58_500))
        assertEquals("0s", sleepLabel(-10))
    }
}
