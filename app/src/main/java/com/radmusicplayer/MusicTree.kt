package com.radmusicplayer

/*
 * The app's description of songs and folders, plus the logic for arranging them.
 *
 * Nothing here touches the screen or the phone, so it can all be tested on a computer.
 * See MusicTreeTest.kt for examples of what each function should do.
 */


/** One audio file. A "data class" is a simple container for related values. */
data class Song(
    val id: Long,
    val title: String,
    /** The "?" means this can be missing (null), because not every file has an artist tag. */
    val artist: String?,
    val album: String?,
    val albumId: Long,
    /** Track number, plus 1000 per disc: 2005 is disc 2, track 5. Zero means unknown. */
    val track: Int,
    /** When the phone first noticed the file, in seconds since 1970. */
    val dateAdded: Long,
    val durationMs: Long,
    val fileName: String,
    /** Storage volume plus folders, such as "external_primary/Music/Rock". */
    val folderPath: String,
)

/** A folder, the folders inside it, and the songs directly in it. */
data class FolderNode(
    val path: String,
    val folders: List<FolderNode>,
    val songs: List<Song>,
) {
    val name: String get() = path.substringAfterLast('/')
    /** Counts songs here and in every folder below. */
    val songCount: Int = songs.size + folders.sumOf { it.songCount }
}

/** The ways a straight list can be sorted. The user picks one per folder. */
enum class SongSort { FOLDER, ALBUM, ARTIST, TITLE, NEWEST, OLDEST }

// A Comparator is a rule for deciding which of two items comes first. Each "then" is a
// tie-breaker, used only when everything before it is equal.

/** A to Z ignoring capital letters, with missing names at the end. */
private val byName: Comparator<String?> = nullsLast(String.CASE_INSENSITIVE_ORDER)

/** Track order. Songs without a track number go last, in file name order. */
private val byTrack: Comparator<Song> =
    compareBy<Song> { if (it.track > 0) it.track else Int.MAX_VALUE }
        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.fileName }

// The album ID keeps two different albums with the same name (say, "Greatest Hits") apart.
private val byAlbum: Comparator<Song> =
    compareBy<Song, String?>(byName) { it.album }.thenBy { it.albumId }.then(byTrack)

private val byTitle: Comparator<Song> =
    compareBy<Song, String>(String.CASE_INSENSITIVE_ORDER) { it.title }.then(byTrack)

/** Every song in this folder and all folders inside it, as one sorted list. */
fun FolderNode.allSongs(sort: SongSort): List<Song> {
    // Walks the tree folder by folder, so songs from the same folder stay together.
    // The function calls itself for each subfolder, which handles any depth of nesting.
    fun collect(node: FolderNode): List<Song> =
        node.songs.sortedWith(byTrack) + node.folders.flatMap(::collect)

    val songs = collect(this)
    return when (sort) {
        SongSort.FOLDER -> songs // Already in folder order from the walk above.
        SongSort.ALBUM -> songs.sortedWith(byAlbum)
        SongSort.ARTIST -> songs.sortedWith(
            compareBy<Song, String?>(byName) { it.artist }.then(byAlbum)
        )
        SongSort.TITLE -> songs.sortedWith(byTitle)
        // Sorting keeps ties in their existing order, so songs copied together stay in track order.
        SongSort.NEWEST -> songs.sortedByDescending { it.dateAdded }
        SongSort.OLDEST -> songs.sortedBy { it.dateAdded }
    }
}

/**
 * One visible line of a folder tree: either a folder or a song.
 * "sealed" means these are the only two kinds, so the compiler checks that we handle both.
 */
sealed interface TreeRow {
    val depth: Int

    data class Folder(val node: FolderNode, override val depth: Int, val expanded: Boolean) : TreeRow
    /** [queue] is the list this song belongs to, which keeps playing after it. */
    data class Track(
        val song: Song,
        override val depth: Int,
        val queue: List<Song>,
        /** The folder or playlist whose shuffle setting applies, or null for search results. */
        val folder: String?,
    ) : TreeRow
}

/**
 * Turns a plain list of songs into one folder tree per storage volume.
 *
 * Android only tells us which folder each song is in, so we work out the folders
 * above it by cutting the path at each "/".
 */
fun buildFolderTree(songs: List<Song>): List<FolderNode> {
    val songsByFolder = songs.groupBy { it.folderPath }
    val childrenByFolder = mutableMapOf<String, MutableSet<String>>()
    val roots = mutableSetOf<String>()
    for (folder in songsByFolder.keys) {
        var path = folder
        while ('/' in path) {
            val parent = path.substringBeforeLast('/')
            childrenByFolder.getOrPut(parent) { mutableSetOf() }.add(path)
            path = parent
        }
        roots.add(path)
    }

    fun node(path: String): FolderNode = FolderNode(
        path = path,
        folders = childrenByFolder[path].orEmpty()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .map(::node),
        songs = songsByFolder[path].orEmpty()
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.fileName }),
    )
    return roots.sorted().map(::node)
}

/** Whether [path] is somewhere inside [folder]. The "/" keeps "Rock" and "Rock Live" apart. */
fun isInside(path: String, folder: String): Boolean = path.startsWith("$folder/")

/** The same, but also true for the folder itself. */
fun isAtOrInside(path: String, folder: String): Boolean = path == folder || isInside(path, folder)

/**
 * Where a folder really is on the phone. [volumes] gives the place of each storage volume by name.
 * Null if its volume is missing, such as a removed SD card.
 */
fun storagePlace(folder: String, volumes: Map<String, String>): String? =
    volumes[folder.substringBefore('/')]?.let { it + folder.removePrefix(folder.substringBefore('/')) }

/** Finds a folder anywhere in these trees, or null if it is not there. */
fun List<FolderNode>.findFolder(path: String): FolderNode? {
    for (node in this) {
        if (node.path == path) return node
        if (isInside(path, node.path)) return node.folders.findFolder(path)
    }
    return null
}

/** True when a folder above this one is selected, which includes this one automatically. */
fun isInsideSelected(path: String, selected: Set<String>): Boolean =
    selected.any { isInside(path, it) }

/**
 * Whether a folder somewhere inside this one is selected. Ignores selected folders that no longer
 * exist, as there would be nothing to find when looking for them.
 */
fun FolderNode.containsSelected(selected: Set<String>): Boolean =
    selected.any { isInside(it, path) && folders.findFolder(it) != null }

/** Selecting a folder replaces any separately selected folders inside it. */
fun toggleFolder(path: String, selected: Set<String>): Set<String> =
    if (path in selected) selected - path
    else selected.filterNot { isInside(it, path) }.toSet() + path

/** Maps each song's ID to the folder it is in, for finding the current song quickly. */
fun List<FolderNode>.songFolders(): Map<Long, String> = buildMap {
    fun visit(node: FolderNode) {
        node.songs.forEach { put(it.id, node.path) }
        node.folders.forEach(::visit)
    }
    this@songFolders.forEach(::visit)
}

/**
 * The folders that must be open for a song in [songFolder] to be visible, from the chosen
 * folder down. Empty if the song is not in any chosen folder.
 */
fun foldersToOpen(
    songFolder: String,
    selected: Set<String>,
    flattened: Set<String>,
): List<String> {
    val top = selected.find { isAtOrInside(songFolder, it) }
        ?: return emptyList()
    // A straight list has no subfolders to open.
    if (top in flattened) return listOf(top)
    // Starts at the song's folder and keeps stepping up until it reaches the chosen folder.
    return generateSequence(songFolder) { if (it == top) null else it.substringBeforeLast('/') }
        .toList()
        .reversed()
}

/**
 * The folders to show in the path at the top of the screen, starting from the chosen folder.
 * If the song is no longer in a chosen folder, starts from the phone's storage instead.
 */
fun foldersInPath(songFolder: String, selected: Set<String>): List<String> =
    foldersToOpen(songFolder, selected, flattened = emptySet()).ifEmpty {
        foldersToOpen(songFolder, setOf(songFolder.substringBefore('/')), flattened = emptySet())
    }

/**
 * Whether this line should be marked as playing: the song itself, or, when it is hidden
 * inside a closed folder, that folder.
 */
fun TreeRow.isPlaying(songId: Long?, songFolder: String?): Boolean = when (this) {
    is TreeRow.Track -> song.id == songId
    is TreeRow.Folder -> !expanded && songFolder != null &&
        isAtOrInside(songFolder, node.path)
}

/**
 * Whether a folder shuffles. A folder without its own setting follows the nearest folder
 * above it that has one.
 */
fun isShuffled(path: String, settings: Map<String, Boolean>): Boolean {
    var current = path
    while (true) {
        settings[current]?.let { return it }
        if ('/' !in current) return false
        current = current.substringBeforeLast('/')
    }
}

/** Switches a folder's shuffle. If it then matches the folder above, it goes back to following it. */
fun toggleShuffle(path: String, settings: Map<String, Boolean>): Map<String, Boolean> {
    val wanted = !isShuffled(path, settings)
    val others = settings - path
    return if (isShuffled(path, others) == wanted) others else others + (path to wanted)
}

/**
 * Lists the lines to show, skipping the contents of closed folders.
 * Top-level folders in [flattened] show one straight list of songs, in the given order,
 * instead of subfolders.
 */
fun visibleRows(
    roots: List<FolderNode>,
    expanded: Set<String>,
    includeSongs: Boolean,
    flattened: Map<String, SongSort> = emptyMap(),
): List<TreeRow> = buildList {
    fun addFolder(node: FolderNode, depth: Int) {
        val isOpen = node.path in expanded
        add(TreeRow.Folder(node, depth, isOpen))
        if (!isOpen) return
        val sort = flattened[node.path]
        if (includeSongs && depth == 0 && sort != null) {
            val songs = node.allSongs(sort)
            songs.forEach { add(TreeRow.Track(it, depth + 1, songs, node.path)) }
            return
        }
        node.folders.forEach { addFolder(it, depth + 1) }
        if (includeSongs) node.songs.forEach { add(TreeRow.Track(it, depth + 1, node.songs, node.path)) }
    }
    roots.forEach { addFolder(it, 0) }
}

/** Turns milliseconds into text such as "3:07" or "1:02:03". */
fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val h = seconds / 3600
    val m = seconds % 3600 / 60
    val s = (seconds % 60).toString().padStart(2, '0')
    return if (h > 0) "$h:${m.toString().padStart(2, '0')}:$s" else "$m:$s"
}
