package com.radmusicplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Each @Test sets up a small example and checks the result. They run on every build, so we
// find out right away if a change breaks something that used to work.

class MusicTreeTest {
    private var nextId = 0L
    private fun song(
        folder: String,
        file: String,
        artist: String? = null,
        album: String? = null,
        albumId: Long = 0,
        track: Int = 0,
        added: Long = 0,
    ) = Song(
        id = nextId++,
        title = file,
        artist = artist,
        album = album,
        albumId = albumId,
        track = track,
        dateAdded = added,
        durationMs = 1_000,
        fileName = file,
        folderPath = folder,
    )

    private val tree = buildFolderTree(
        listOf(
            song("p/Music/Rock", "b.mp3"),
            song("p/Music/Rock", "A.mp3"),
            song("p/Music/Jazz/Live", "c.mp3"),
            song("p/Music", "d.mp3"),
            song("p", "root.mp3"),
            song("sd/Music", "e.mp3"),
        )
    )

    @Test
    fun `builds nested folders and counts songs inside them`() {
        assertEquals(listOf("p", "sd"), tree.map { it.path })
        assertEquals(5, tree[0].songCount)
        val music = tree.findFolder("p/Music")!!
        assertEquals(listOf("Jazz", "Rock"), music.folders.map { it.name })
        assertEquals(4, music.songCount)
    }

    @Test
    fun `sorts songs ignoring capital letters`() {
        val rock = tree.findFolder("p/Music/Rock")!!
        assertEquals(listOf("A.mp3", "b.mp3"), rock.songs.map { it.fileName })
    }

    @Test
    fun `a folder is not inside one whose name merely starts the same`() {
        assertEquals(true, isInside("p/Rock/Live", "p/Rock"))
        assertEquals(false, isInside("p/Rock Live", "p/Rock"))
        assertEquals(false, isInside("p/Rock", "p/Rock"))
        assertEquals(true, isAtOrInside("p/Rock", "p/Rock"))
        assertEquals(false, isAtOrInside("p/Rock Live", "p/Rock"))
    }

    @Test
    fun `missing and similarly named folders are not found`() {
        assertNull(tree.findFolder("p/Music/Roc"))
        assertNull(tree.findFolder("p/Podcasts"))
    }

    @Test
    fun `selecting a folder replaces folders inside it`() {
        val before = setOf("p/Music/Rock", "p/Music2")
        assertEquals(setOf("p/Music", "p/Music2"), toggleFolder("p/Music", before))
        assertEquals(setOf("p/Music2"), toggleFolder("p/Music/Rock", before))
    }

    @Test
    fun `only folders inside a selected one are inherited`() {
        val selected = setOf("p/Music")
        assertTrue(isInsideSelected("p/Music/Rock", selected))
        assertFalse(isInsideSelected("p/Music", selected))
        assertFalse(isInsideSelected("p/Music2", selected))
    }

    @Test
    fun `folders show when something further inside is selected`() {
        fun contains(path: String, vararg selected: String) =
            tree.findFolder(path)!!.containsSelected(setOf(*selected))
        assertTrue(contains("p", "p/Music/Jazz/Live"))
        assertTrue(contains("p/Music", "p/Music/Jazz/Live"))
        assertFalse(contains("p/Music/Rock", "p/Music/Jazz/Live"))
        assertFalse(contains("p/Music", "p/Music")) // Itself is not inside itself.
        assertFalse(contains("p", "p/Music/Deleted")) // No longer on the phone.
    }

    @Test
    fun `closed folders hide their contents`() {
        assertEquals(2, visibleRows(tree, emptySet(), true).size)
        val open = setOf("p", "p/Music")
        // p, Music, Jazz, Rock, sd, plus d.mp3 and root.mp3 when songs are shown
        assertEquals(5, visibleRows(tree, open, false).size)
        assertEquals(7, visibleRows(tree, open, true).size)
    }

    @Test
    fun `flattened folder is one sorted list without subfolders`() {
        val music = listOf(tree.findFolder("p/Music")!!)
        val rows = visibleRows(music, setOf("p/Music"), true, flattened = mapOf("p/Music" to SongSort.TITLE))
        assertEquals("p/Music", (rows.first() as TreeRow.Folder).node.path)
        assertEquals(
            listOf("A.mp3", "b.mp3", "c.mp3", "d.mp3"),
            rows.drop(1).map { (it as TreeRow.Track).song.fileName },
        )
    }

    @Test
    fun `flattening applies only to open top-level folders`() {
        val music = listOf(tree.findFolder("p/Music")!!)
        assertEquals(1, visibleRows(music, emptySet(), true, mapOf("p/Music" to SongSort.TITLE)).size)
        val open = setOf("p/Music", "p/Music/Jazz")
        assertEquals(
            visibleRows(music, open, true),
            visibleRows(music, open, true, flattened = mapOf("p/Music/Jazz" to SongSort.TITLE)),
        )
    }

    // File names are in the "wrong" order on purpose, so only the tags can sort them.
    private val mixed = buildFolderTree(
        listOf(
            song("m/Zed", "z.mp3", "Zed", "Greatest Hits", albumId = 9, track = 1, added = 50),
            song("m/311/Music", "y.mp3", "311", "Music", 1, track = 1, added = 30),
            song("m/311/Music", "a.mp3", "311", "Music", 1, track = 2, added = 30),
            song("m/311/Music", "b.mp3", "311", "Music", 1, track = 2001, added = 30),
            song("m/311/Hits", "x.mp3", "311", "Greatest Hits", 2, track = 1, added = 40),
            song("m/311/Hits", "w.mp3", "311", "Greatest Hits", 2, track = 2, added = 40),
            song("m/311 Tribute", "t.mp3", null, null, track = 0, added = 10),
        )
    ).single()

    private fun order(sort: SongSort) =
        mixed.allSongs(sort).joinToString("") { it.fileName.substringBefore('.') }

    @Test
    fun `folder sort keeps an artist folder together, by album then track`() {
        assertEquals("xwyabtz", order(SongSort.FOLDER))
    }

    @Test
    fun `album sort keeps albums with the same name apart`() {
        assertEquals("xwzyabt", order(SongSort.ALBUM))
    }

    @Test
    fun `artist sort puts songs without an artist last`() {
        assertEquals("xwyabzt", order(SongSort.ARTIST))
    }

    @Test
    fun `title sort is alphabetical`() {
        assertEquals("abtwxyz", order(SongSort.TITLE))
    }

    @Test
    fun `date sorts keep songs added together in track order`() {
        assertEquals("zxwyabt", order(SongSort.NEWEST))
        assertEquals("tyabxwz", order(SongSort.OLDEST))
    }

    @Test
    fun `a song plays on through the list it was tapped in`() {
        val music = listOf(tree.findFolder("p/Music")!!)
        val open = setOf("p/Music", "p/Music/Rock")
        fun queueOf(file: String, flat: Map<String, SongSort>) = visibleRows(music, open, true, flat)
            .filterIsInstance<TreeRow.Track>().first { it.song.fileName == file }
            .queue.map { it.fileName }
        assertEquals(listOf("A.mp3", "b.mp3"), queueOf("b.mp3", emptyMap()))
        assertEquals(
            listOf("A.mp3", "b.mp3", "c.mp3", "d.mp3"),
            queueOf("b.mp3", mapOf("p/Music" to SongSort.TITLE)),
        )
    }

    @Test
    fun `marks the playing song, or the closed folder hiding it`() {
        val all = tree.songFolders()
        val id = tree.findFolder("p/Music/Jazz/Live")!!.songs.single().id
        assertEquals("p/Music/Jazz/Live", all[id])
        fun marked(vararg open: String) = visibleRows(tree, open.toSet(), true)
            .filter { it.isPlaying(id, all[id]) }
            .map { if (it is TreeRow.Folder) it.node.path else "song" }
        assertEquals(listOf("p"), marked())
        assertEquals(listOf("p/Music/Jazz"), marked("p", "p/Music"))
        assertEquals(
            listOf("song"),
            marked("p", "p/Music", "p/Music/Jazz", "p/Music/Jazz/Live"),
        )
    }

    @Test
    fun `opens every folder down to the song`() {
        val chosen = setOf("p/Music", "p/Pod")
        assertEquals(
            listOf("p/Music", "p/Music/Jazz", "p/Music/Jazz/Live"),
            foldersToOpen("p/Music/Jazz/Live", chosen, emptySet()),
        )
        assertEquals(listOf("p/Music"), foldersToOpen("p/Music", chosen, emptySet()))
        // A straight list only needs its main folder open.
        assertEquals(listOf("p/Music"), foldersToOpen("p/Music/Jazz", chosen, setOf("p/Music")))
        assertEquals(emptyList<String>(), foldersToOpen("p/Music2", chosen, emptySet()))
    }

    @Test
    fun `finds the folder each line belongs to`() {
        // 0 p, 1 Music, 2 Jazz (closed), 3 Rock, 4 A.mp3, 5 b.mp3, 6 d.mp3, 7 root.mp3, 8 sd
        val rows = visibleRows(tree, setOf("p", "p/Music", "p/Music/Rock"), true)
        assertEquals(9, rows.size)
        val parents = rows.indices.map { parentFolderIndex(rows, it) }
        assertEquals(listOf(null, 0, 1, 1, 3, 3, 1, 0, null), parents)
        assertNull(parentFolderIndex(rows, 99))
    }

    @Test
    fun `pins the folder containing the first line below it`() {
        // The same lines as above. Scrolling moves both positions down together.
        val rows = visibleRows(tree, setOf("p", "p/Music", "p/Music/Rock"), true)
        val pinned = (0..7).map { pinnedFolderIndex(rows, first = it, below = it + 1) }
        assertEquals(
            listOf(
                0, // below: Music, so p
                1, // below: Jazz, so Music
                1, // below: Rock, still Music
                3, // below: A.mp3, so Rock
                3, // below: b.mp3, still Rock
                1, // below: d.mp3, back to Music
                0, // below: root.mp3, back to p
                0, // below: sd, a main folder, so p stays until sd reaches the top
            ),
            pinned,
        )
        // A closed main folder at the top has nothing to pin.
        assertNull(pinnedFolderIndex(rows, first = 8, below = 8))
    }

    @Test
    fun `folder path starts at the chosen folder`() {
        assertEquals(
            listOf("p/a/Music", "p/a/Music/Rock"),
            foldersInPath("p/a/Music/Rock", setOf("p/a/Music")),
        )
        assertEquals(listOf("p/a/Music"), foldersInPath("p/a/Music", setOf("p/a/Music")))
        // Not in a chosen folder, so the whole path is shown.
        assertEquals(listOf("p", "p/a", "p/a/Pod"), foldersInPath("p/a/Pod", setOf("p/a/Music")))
    }

    @Test
    fun `formats durations`() {
        assertEquals("0:05", formatDuration(5_999))
        assertEquals("3:07", formatDuration(187_000))
        assertEquals("1:02:03", formatDuration(3_723_000))
    }

    @Test
    fun `back closes one folder at a time until all are closed`() {
        val tree = buildFolderTree(listOf(song("p/Music/311/Blue", "a.mp3"), song("p/Other", "b.mp3")))
        val roots = listOf("p/Music", "p/Other").map { tree.findFolder(it)!! }
        var open = setOf("p/Music", "p/Music/311", "p/Music/311/Blue")
        val closed = mutableListOf<String>()
        while (true) {
            val rows = visibleRows(roots, open, includeSongs = true)
            // Looking at the deepest line, as after opening the app.
            val deepest = rows.indices.maxBy { rows[it].depth }
            val index = folderToClose(rows, 0, parentFolderIndex(rows, deepest), null) ?: break
            val path = (rows[index] as TreeRow.Folder).node.path
            closed += path
            open = open - path
        }
        assertEquals(listOf("p/Music/311/Blue", "p/Music/311", "p/Music"), closed)
        // Nothing pinned: an open folder further down is found too.
        val rows = visibleRows(roots, setOf("p/Other"), includeSongs = true)
        assertEquals(1, folderToClose(rows, 0, null, null))
    }

    @Test
    fun `back starts with the folders around the current song`() {
        val tree = buildFolderTree(
            listOf(song("p/Music/311/Blue", "a.mp3"), song("p/Music/311 Live", "b.mp3"), song("p/Other", "c.mp3"))
        )
        val roots = listOf("p/Music", "p/Other").map { tree.findFolder(it)!! }
        var open = setOf("p/Music", "p/Music/311", "p/Music/311/Blue", "p/Music/311 Live", "p/Other")
        val closed = mutableListOf<String>()
        while (true) {
            val rows = visibleRows(roots, open, includeSongs = true)
            // Scrolled to the very end, where another folder is pinned.
            val pinned = parentFolderIndex(rows, rows.lastIndex)
            val index = folderToClose(rows, rows.lastIndex, pinned, "p/Music/311/Blue") ?: break
            val path = (rows[index] as TreeRow.Folder).node.path
            closed += path
            open = open - path
        }
        assertEquals(listOf("p/Music/311/Blue", "p/Music/311", "p/Music", "p/Other"), closed)
    }

    @Test
    fun `finds where a folder is on the phone`() {
        val volumes = mapOf("external_primary" to "/storage/emulated/0", "1a2b-3c4d" to "/storage/1A2B-3C4D")
        assertEquals("/storage/emulated/0/Music/Rock", storagePlace("external_primary/Music/Rock", volumes))
        assertEquals("/storage/1A2B-3C4D/Music", storagePlace("1a2b-3c4d/Music", volumes))
        // The whole storage can be ticked too.
        assertEquals("/storage/emulated/0", storagePlace("external_primary", volumes))
        // An SD card that has been taken out.
        assertEquals(null, storagePlace("9999-0000/Music", volumes))
    }
}
