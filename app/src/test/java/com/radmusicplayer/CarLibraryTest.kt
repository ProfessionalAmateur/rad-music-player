package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarLibraryTest {
    private var nextId = 1L
    private fun song(folder: String, title: String, artist: String? = null) = Song(
        id = nextId++, title = title, artist = artist, album = null, albumId = 0, track = 0,
        dateAdded = 0, durationMs = 1_000, fileName = "$title.mp3", folderPath = folder,
    )

    private val amber = song("p/Music/311/Blue", "Amber", artist = "311")
    private val down = song("p/Music/311/Blue", "Down", artist = "311")
    private val loose = song("p/Music", "Loose")
    private val secret = song("p/Private", "Secret")
    private val tree = buildFolderTree(listOf(amber, down, loose, secret))
    private val choices = LibraryChoices(selected = setOf("p/Music"))

    private fun names(id: String, choices: LibraryChoices = this.choices) =
        carEntries(id, tree, choices)?.map {
            when (it) {
                CarEntry.FoldersTab -> "Folders tab"
                CarEntry.NowPlaying -> "Now playing"
                CarEntry.PlaylistsTab -> "Playlists tab"
                is CarEntry.PlaylistTile -> "${it.playlist.name} (${it.songCount})"
                is CarEntry.Folder -> it.node.name + "/"
                is CarEntry.Track -> it.song.title
                is CarEntry.Part -> "${it.first}-${it.last} ${it.from}-${it.to}"
            }
        }

    @Test
    fun `lists chosen folders, then what is inside them`() {
        assertEquals(listOf("Folders tab"), names(CAR_ROOT))
        assertEquals(listOf("Music/"), names(CAR_FOLDERS))
        assertEquals(listOf("311/", "Loose"), names(carFolderId("p/Music")))
        assertEquals(listOf("Amber", "Down"), names(carFolderId("p/Music/311/Blue")))
    }

    @Test
    fun `gives each chosen folder its own tile`() {
        val both = choices.copy(selected = setOf("p/Private", "p/Music"))
        val tiles = carEntries(CAR_FOLDERS, tree, both)!!.map { (it as CarEntry.Folder).tile }
        assertEquals(listOf(0, 1), tiles)
        // Folders further down use a plain icon.
        assertNull((carEntries(carFolderId("p/Music"), tree, both)!![0] as CarEntry.Folder).tile)
    }

    @Test
    fun `uses the user's folder order, without changing the colors`() {
        val both = choices.copy(selected = setOf("p/Private", "p/Music"), order = listOf("p/Private"))
        val tiles = carEntries(CAR_FOLDERS, tree, both)!!.map { it as CarEntry.Folder }
        assertEquals(listOf("Private", "Music"), tiles.map { it.node.name })
        assertEquals(listOf(1, 0), tiles.map { it.tile })
    }

    @Test
    fun `new folders go last and unticked ones are left out`() {
        val order = listOf("Pod", "Gone", "Media")
        assertEquals(
            listOf("Pod", "Media", "Blues", "Rock"),
            orderedFolders(setOf("Rock", "Media", "Blues", "Pod"), order),
        )
    }

    @Test
    fun `moves a dragged folder`() {
        val list = listOf("A", "B", "C")
        assertEquals(listOf("B", "C", "A"), list.withMoved("A", 2))
        assertEquals(listOf("C", "A", "B"), list.withMoved("C", 0))
        assertEquals(listOf("A", "C", "B"), list.withMoved("B", 99))
        assertEquals(list, list.withMoved("B", 1))
    }

    @Test
    fun `puts the way back to the player first, only among the tiles`() {
        val tiles = carEntries(CAR_FOLDERS, tree, choices, hasSong = true)!!
        assertEquals(CarEntry.NowPlaying, tiles[0])
        // The folder keeps the color it had without the extra tile.
        assertEquals(0, (tiles[1] as CarEntry.Folder).tile)
        val inside = carEntries(carFolderId("p/Music"), tree, choices, hasSong = true)!!
        assertTrue(CarEntry.NowPlaying !in inside)
    }

    @Test
    fun `lists and plays playlists, but only songs from chosen folders`() {
        val gym = Playlist(5, "Gym", listOf(down, secret, loose).map { it.toPlaylistSong() })
        val withGym = choices.copy(playlists = listOf(gym))
        assertEquals(listOf("Folders tab", "Playlists tab"), names(CAR_ROOT, withGym))
        assertEquals(listOf("Gym (2)"), names(CAR_PLAYLISTS, withGym))
        assertEquals(listOf("Down", "Loose"), names(gym.key, withGym))
        val queue = CarQueue(listOf(down, loose), 1, gym.key, shuffle = false)
        assertEquals(queue, carQueue(carSongId(loose, gym.key), tree, withGym))
        assertEquals(queue.copy(index = 0), spokenPlaylist("gym playlist", tree, withGym))
    }

    @Test
    fun `search puts matching titles first and plays the results in order`() {
        val blue = song("p/Music", "Out of the Blue")
        val bigger = buildFolderTree(listOf(amber, down, blue))
        assertEquals(listOf(blue, amber, down), searchSongs("blue", bigger, choices))
        val queue = carQueue(carSongId(amber, carSearchKey("blue")), bigger, choices)
        assertEquals(CarQueue(listOf(blue, amber, down), 1, null, shuffle = false), queue)
    }

    @Test
    fun `keeps folders that were not chosen out of the car`() {
        assertNull(names(carFolderId("p/Private")))
        assertNull(names(carFolderId("p")))
        assertNull(carQueue(carSongId(secret, "p/Private"), tree, choices))
        assertTrue(songsMatching("secret", tree, choices).isEmpty())
    }

    @Test
    fun `shows a straight list in its chosen order`() {
        val straight = choices.copy(
            flattened = setOf("p/Music"),
            sorts = mapOf("p/Music" to SongSort.TITLE),
        )
        assertEquals(listOf("Amber", "Down", "Loose"), names(carFolderId("p/Music"), straight))
        val queue = carQueue(carSongId(loose, "p/Music"), tree, straight)!!
        assertEquals(3, queue.songs.size)
        assertEquals(2, queue.index)
    }

    @Test
    fun `plays the rest of the folder, with that folder's shuffle setting`() {
        val shuffled = choices.copy(shuffles = mapOf("p/Music/311" to true))
        val queue = carQueue(carSongId(down, "p/Music/311/Blue"), tree, shuffled)
        assertEquals(CarQueue(listOf(amber, down), 1, "p/Music/311/Blue", shuffle = true), queue)
    }

    @Test
    fun `has nothing to play for a deleted song or a damaged ID`() {
        assertNull(carQueue("song:999:p/Music", tree, choices))
        assertNull(carQueue("song:oops", tree, choices))
        assertNull(carQueue(carFolderId("p/Music"), tree, choices))
    }

    @Test
    fun `describes the same item that was listed`() {
        val playlist = Playlist(7, "Gym", listOf(amber.toPlaylistSong()))
        val all = choices.copy(playlists = listOf(playlist))
        val lists = listOf(CAR_ROOT, CAR_PLAYLISTS, playlist.key, carFolderId("p/Music/311/Blue"))
        for (list in lists) for (entry in carEntries(list, tree, all).orEmpty()) {
            val id = when (entry) {
                CarEntry.FoldersTab -> CAR_FOLDERS
                CarEntry.PlaylistsTab -> CAR_PLAYLISTS
                CarEntry.NowPlaying -> CAR_NOW_PLAYING
                is CarEntry.PlaylistTile -> entry.playlist.key
                is CarEntry.Folder -> carFolderId(entry.node.path)
                is CarEntry.Track -> carSongId(entry.song, entry.folder)
                is CarEntry.Part -> entry.id
            }
            assertEquals(entry, carEntry(id, tree, all))
        }
        assertNull(carEntry(carFolderId("p/Private"), tree, all))
        assertNull(carEntry("nonsense", tree, all))
    }

    @Test
    fun `finds spoken requests by the user's own folder name`() {
        val named = choices.copy(names = mapOf("p/Music/311" to "Road Trip"))
        assertEquals(listOf(amber, down), songsMatching("road trip", tree, named))
    }

    @Test
    fun `keeps a typed name only if it differs from the real one`() {
        assertEquals("Podcasts", customNameFor("  Podcasts ", "media"))
        assertNull(customNameFor("   ", "media"))
        assertNull(customNameFor("media", "media"))
    }

    @Test
    fun `finds spoken requests by title, artist or folder`() {
        assertEquals(listOf(amber), songsMatching("amber 311", tree, choices))
        assertEquals(listOf(amber, down), songsMatching(" BLUE ", tree, choices))
        assertTrue(songsMatching("", tree, choices).isEmpty())
        assertTrue(songsMatching("polka", tree, choices).isEmpty())
    }

    @Test
    fun `splits long lists into parts without losing songs or shortening playback`() {
        val songs = List(621) { i ->
            song("p/Music/Artist ${(i / 100)}", "Song ${i.toString().padStart(3, '0')}")
        }
        val tree = buildFolderTree(songs)
        val flat = choices.copy(flattened = setOf("p/Music"))
        val id = carFolderId("p/Music")
        assertEquals(
            listOf("Artist 0-Artist 2 1-207", "Artist 2-Artist 4 208-414", "Artist 4-Artist 6 415-621"),
            carEntries(id, tree, flat)!!.map { it as CarEntry.Part }
                .map { "${it.first}-${it.last} ${it.from}-${it.to}" },
        )
        val parts = carEntries(id, tree, flat)!!.map { it as CarEntry.Part }
        val tracks = parts.flatMap { carEntries(it.id, tree, flat)!! }.map { it as CarEntry.Track }
        assertEquals(songs.map { it.id }, tracks.map { it.song.id })
        // A song picked from the last part still plays as one of all 621.
        val queue = carQueue(carSongId(tracks[500].song, tracks[500].folder), tree, flat)!!
        assertEquals(621 to 500, queue.songs.size to queue.index)
        assertEquals(parts[1], carEntry(parts[1].id, tree, flat))
        assertEquals(emptyList<CarEntry>(), carEntries("part:9:$id", tree, flat))
        assertNull(carEntries("part:0:folder:p/Private", tree, flat))

        val byDate = flat.copy(sorts = mapOf("p/Music" to SongSort.NEWEST))
        assertNull((carEntries(id, tree, byDate)!![0] as CarEntry.Part).first)
    }

    @Test
    fun `a list that just fits is not split`() {
        val tree = buildFolderTree(List(MAX_CAR_SONGS) { song("p/Music", "Song $it") })
        assertTrue(carEntries(carFolderId("p/Music"), tree, choices)!!.all { it is CarEntry.Track })
    }

    @Test
    fun `long playlists are split too`() {
        val songs = List(301) { song("p/Music", "Song $it") }
        val playlist = Playlist(1, "Long", songs.map { PlaylistSong(it.path, it.title, it.artist) })
        val own = choices.copy(playlists = listOf(playlist))
        val tree = buildFolderTree(songs)
        val parts = carEntries(playlist.key, tree, own)!!.map { it as CarEntry.Part }
        assertEquals(listOf(1 to 150, 151 to 301), parts.map { it.from to it.to })
        assertEquals(151, carEntries(parts[1].id, tree, own)!!.size)
    }
}
