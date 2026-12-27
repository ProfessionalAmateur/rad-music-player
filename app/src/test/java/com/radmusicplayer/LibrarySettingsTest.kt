package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Test

/** The saved form must never change, or people would lose their choices when they update. */
class LibrarySettingsTest {
    @Test
    fun `reads sort orders saved by earlier versions`() {
        val saved = setOf("external_primary/Music=ALBUM", "p/A=B=NEWEST", "p/Old=GONE")
        // Folder names may contain "=". An unknown sort order is ignored.
        val sorts = mapOf("external_primary/Music" to SongSort.ALBUM, "p/A=B" to SongSort.NEWEST)
        assertEquals(sorts, sortsFromTexts(saved))
        assertEquals(saved - "p/Old=GONE", sortsToTexts(sorts))
    }

    @Test
    fun `reads shuffle settings saved by earlier versions`() {
        val saved = setOf("external_primary/Music=true", "p/A=B=false", "playlist:5=true")
        val shuffles =
            mapOf("external_primary/Music" to true, "p/A=B" to false, "playlist:5" to true)
        assertEquals(shuffles, shufflesFromTexts(saved))
        assertEquals(saved, shufflesToTexts(shuffles))
    }
}
