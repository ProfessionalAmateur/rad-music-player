package com.radmusicplayer

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerLogicTest {
    @Test
    fun `skips stay inside the song`() {
        assertEquals(70_000, skipTarget(60_000, 10_000, 180_000))
        assertEquals(0, skipTarget(5_000, -10_000, 180_000))
        assertEquals(180_000, skipTarget(170_000, 60_000, 180_000))
    }

    @Test
    fun `barely started and finished songs have no place to remember`() {
        assertNull(positionToRemember(4_999, 180_000))
        assertEquals(90_000L, positionToRemember(90_000, 180_000))
        assertNull(positionToRemember(178_000, 180_000))
        // An unknown length is stored as zero, and the place is still worth keeping.
        assertEquals(90_000L, positionToRemember(90_000, 0))
    }

    private val stored = mutableMapOf<String, String?>()
    private val places = FolderPlaces({ stored[it] }, { folder, value -> stored[folder] = value })

    @Test
    fun `changing songs in the same folder starts the first one over`() {
        places.save("Rock", "1", 60_000, 180_000)
        places.save("Rock", "2", 0, 180_000)
        assertEquals(0, places.startOf("Rock", "1"))
    }

    @Test
    fun `a song resumes after playing something in another folder`() {
        places.save("Rock", "1", 60_000, 180_000)
        places.save("Jazz", "7", 90_000, 180_000)
        assertEquals(60_000, places.startOf("Rock", "1"))
        assertEquals(90_000, places.startOf("Jazz", "7"))
        // Only the folder's last song resumes, not others in it.
        assertEquals(0, places.startOf("Rock", "2"))
    }

    @Test
    fun `a finished song starts over`() {
        places.save("Rock", "1", 60_000, 180_000)
        places.save("Rock", "1", 180_000, 180_000)
        assertEquals(0, places.startOf("Rock", "1"))
    }

    @Test
    fun `bluetooth starts music only when turned on and not for unticked devices`() {
        val on = AutoPlaySettings(onBluetooth = true, skippedDevices = setOf("speaker"))
        assertEquals(true, on.allows("car"))
        assertEquals(false, on.allows("speaker"))
        assertEquals(false, on.copy(onBluetooth = false).allows("car"))
    }

    @Test
    fun `folders follow the nearest shuffle setting above them`() {
        val settings = mapOf("p/Music" to true, "p/Music/Books" to false)
        assertEquals(true, isShuffled("p/Music/Rock/Live", settings))
        assertEquals(false, isShuffled("p/Music/Books/One", settings))
        assertEquals(false, isShuffled("p/Music2", settings))
        assertEquals(false, isShuffled("p", settings))
    }

    @Test
    fun `switching shuffle twice returns to following the folder above`() {
        val start = mapOf("p/Music" to true)
        val off = toggleShuffle("p/Music/Rock", start)
        assertEquals(start + ("p/Music/Rock" to false), off)
        assertEquals(start, toggleShuffle("p/Music/Rock", off))
    }

    /** The rows on screen after scrolling a list of rows with these [heights]. */
    private fun visibleRows(heights: List<Int>, scrolled: Int, screen: Int): List<VisibleRow> {
        var top = -scrolled
        return heights.mapIndexed { index, height ->
            VisibleRow(index, top, height).also { top += height }
        }.filter { it.top < screen && it.top + it.height > 0 }
    }

    @Test
    fun `scroll bar is hidden when everything fits`() {
        assertNull(scrollPosition(5, visibleRows(List(5) { 100 }, 0, 1000), 1000))
        assertNull(scrollPosition(0, emptyList(), 1000))
    }

    @Test
    fun `scroll bar handle moves from top to bottom`() {
        fun at(scrolled: Int) =
            scrollPosition(100, visibleRows(List(100) { 100 }, scrolled, 1000), 1000)!!
        assertEquals(0f, at(0).fraction)
        assertEquals(0.5f, at(4_500).fraction, 0.001f)
        assertEquals(1f, at(9_000).fraction)
        assertEquals(0.1f, at(4_550).visibleFraction, 0.001f)
    }

    @Test
    fun `scroll bar glides evenly past folders and songs of different heights`() {
        // Closed folders, then a few songs, over and over.
        val heights = List(200) { if (it % 25 < 12) 132 else 144 }
        val end = heights.sum() - 1500
        val steps = (0..end step 10)
            .map { scrollPosition(200, visibleRows(heights, it, 1500), 1500)!!.fraction }
            .zipWithNext { before, after -> after - before }
        val even = 10f / end
        assertEquals(even, steps.min(), even * 0.15f)
        assertEquals(even, steps.max(), even * 0.15f)
    }

    @Test
    fun `skip buttons show whole minutes as minutes`() {
        assertEquals("10s", shortSkipName(10))
        assertEquals("1m", shortSkipName(60))
        assertEquals("10m", shortSkipName(600))
    }

    @Test
    fun `the button offers pause while music waits for a phone call to end`() {
        // A call holds the music up, but the player is still ready and wants to play.
        assertEquals(true, isMeantToPlay(playWhenReady = true, Player.STATE_READY))
        assertEquals(true, isMeantToPlay(playWhenReady = true, Player.STATE_BUFFERING))
        assertEquals(false, isMeantToPlay(playWhenReady = false, Player.STATE_READY))
        // After an error or at the end of the list, the button offers play.
        assertEquals(false, isMeantToPlay(playWhenReady = true, Player.STATE_IDLE))
        assertEquals(false, isMeantToPlay(playWhenReady = true, Player.STATE_ENDED))
    }

    @Test
    fun `only settings that change the car lists refresh them`() {
        assertEquals(true, changesCarLists(KEY_FOLDERS))
        assertEquals(true, changesCarLists(KEY_ORDER))
        assertEquals(true, changesCarLists("folder_name:p/Music"))
        assertEquals(true, changesCarLists(null))
        assertEquals(false, changesCarLists(KEY_SHUFFLES))
        assertEquals(false, changesCarLists("sleep_minutes"))
        assertEquals(true, changesSkipButtons("short_skip_seconds"))
        assertEquals(false, changesSkipButtons(KEY_FOLDERS))
    }

    @Test
    fun `a player restarted during a drive knows it is the same drive`() {
        val now = 1_800_000_000_000
        assertEquals(true, isSameDrive(now - 60_000, now))
        assertEquals(false, isSameDrive(now - 10 * 60_000, now))
        assertEquals(false, isSameDrive(0, now)) // Nothing noted.
        assertEquals(false, isSameDrive(now + 60_000, now)) // The clock was set back.
    }

    @Test
    fun `previous on the driving screen restarts the song first and then goes back`() {
        assertEquals(true, previousRestarts(60_000, hasPrevious = true, restartFirst = true))
        assertEquals(false, previousRestarts(500, hasPrevious = true, restartFirst = true))
        // The first song has nothing before it, so it always restarts.
        assertEquals(true, previousRestarts(500, hasPrevious = false, restartFirst = true))
        // The main player goes straight to the previous song.
        assertEquals(false, previousRestarts(60_000, hasPrevious = true, restartFirst = false))
    }

    @Test
    fun `only the other earbud soon after the first is ignored`() {
        val left = EarbudConnection("left", 1_000)
        assertEquals(false, isSecondEarbud(null, left))
        assertEquals(true, isSecondEarbud(left, EarbudConnection("right", 30_000)))
        assertEquals(false, isSecondEarbud(left, EarbudConnection("left", 30_000)))
        assertEquals(false, isSecondEarbud(left, EarbudConnection("right", 600_000)))
    }
}
