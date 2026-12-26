package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistTest {
    private var nextId = 1L
    private fun song(folder: String, title: String, file: String = "$title.mp3") = Song(
        id = nextId++, title = title, artist = null, album = null, albumId = 0, track = 0,
        dateAdded = 0, durationMs = 1_000, fileName = file, folderPath = folder,
    )

    private val amber = song("phone/Music/311", "Amber")
    private val down = song("phone/Music/311", "Down")
    private val gym = Playlist(1, "Gym", listOf(down.toPlaylistSong(), amber.toPlaylistSong()))

    private fun found(playlist: Playlist, vararg songs: Song) =
        SongIndex(songs.toList()).tracks(playlist).map { it.song }

    @Test
    fun `keeps the playlist's own order and leaves out missing files`() {
        assertEquals(listOf(down, amber), found(gym, amber, down))
        assertEquals(listOf(amber), found(gym, amber))
    }

    @Test
    fun `finds a song again after its file or SD card moved`() {
        val otherCard = song("card9/Music/311", "Amber")
        val otherFolder = song("phone/Old/Rock", "Amber")
        assertEquals(listOf(otherCard), found(gym, otherCard))
        assertEquals(listOf(otherFolder), found(gym, otherFolder))
        // Two possible files: better to show it as missing than to guess wrong.
        assertTrue(found(gym, song("phone/A", "Amber"), song("phone/B", "Amber")).isEmpty())
        // The same file name with another title is a different song.
        assertTrue(found(gym, song("phone/A", "Other", file = "Amber.mp3")).isEmpty())
    }

    @Test
    fun `adds, removes and moves songs`() {
        val loose = song("phone/Music", "Loose").toPlaylistSong()
        assertEquals(3, gym.with(listOf(loose, amber.toPlaylistSong())).songs.size)
        assertEquals(listOf("Amber"), gym.without(down.path).songs.map { it.title })
        val swapped = gym.swapped(gym.songs[0], gym.songs[1])
        assertEquals(listOf("Amber", "Down"), swapped.songs.map { it.title })
    }

    @Test
    fun `importing never overwrites a playlist`() {
        val copy = gym.copy(id = 77)
        val different = Playlist(1, "Gym", listOf(amber.toPlaylistSong()))
        assertEquals(listOf(gym), mergeImported(listOf(gym), listOf(copy)))
        val merged = mergeImported(listOf(gym), listOf(different))
        assertEquals(gym, merged[0])
        assertEquals("Gym (2)", merged[1].name)
        assertEquals(2, merged.map { it.id }.distinct().size)
    }

    @Test
    fun `numbers a name that is taken`() {
        assertEquals("Gym", uniqueName("Gym", listOf("Car")))
        assertEquals("gym (3)", uniqueName("gym", listOf("Gym", "Gym (2)")))
    }

    @Test
    fun `understands spoken playlist names`() {
        assertEquals(gym, playlistNamed("my gym playlist", listOf(gym)))
        assertNull(playlistNamed("gym music", listOf(gym)))
        assertNull(playlistNamed("playlist", listOf(gym)))
    }

    @Test
    fun `play next follows the current song even when shuffled`() {
        // Playing song 2, with 0, 3 and 1 still to come. The new song becomes number 3.
        assertEquals(listOf(2, 3, 0, 4, 1), orderAfterInsert(listOf(2, 0, 3, 1), current = 2))
        assertEquals(listOf(0, 1), orderAfterInsert(listOf(0), current = 0))
    }
}
