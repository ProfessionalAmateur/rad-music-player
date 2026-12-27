package com.radmusicplayer

/*
 * Decides what Android Auto lists, and which songs play when one is picked in the car.
 *
 * Android Auto draws its own screens. It only asks "what is inside this?" and "play this", using
 * short text IDs that we make up here. This is plain logic; MusicBrowser.kt does the talking.
 */

/**
 * The ID of the starting point. Android Auto shows what is inside it as tabs along the top, with
 * room for about four, so it holds one tab for all folders instead of a tab for each.
 */
const val CAR_ROOT = "root"

/** The ID of the Folders tab, which holds the chosen folders. */
const val CAR_FOLDERS = "folders"

/** The ID of the Playlists tab, which only appears when there are playlists. */
const val CAR_PLAYLISTS = "playlists"

/** Marks a list of search results. The words searched for come after it. */
private const val SEARCH_KEY = "search:"

/** The ID of the tile that goes back to the player. */
const val CAR_NOW_PLAYING = "now_playing"
private const val PART_ID = "part:"
private const val FOLDER_ID = "folder:"
private const val SONG_ID = "song:"

fun carFolderId(path: String) = FOLDER_ID + path

/**
 * Includes where the song was listed, because the rest of that list should play after it. That is
 * a folder path, a playlist's key, or a search.
 */
fun carSongId(song: Song, folder: String) = "$SONG_ID${song.id}:$folder"

fun carSearchKey(query: String) = SEARCH_KEY + query

/**
 * The most songs to list together. Only about 450 to 650 fit in one message to Android Auto, and
 * any beyond that vanish without a warning. 300 leaves room for long names.
 */
const val MAX_CAR_SONGS = 300

fun isCarSongId(id: String) = id.startsWith(SONG_ID)

/** One item in the car: a tab, a folder or playlist to open, a song, or the way to the player. */
sealed interface CarEntry {
    data object FoldersTab : CarEntry
    data object PlaylistsTab : CarEntry
    data object NowPlaying : CarEntry
    /** [songCount] leaves out songs that are not on the phone. */
    data class PlaylistTile(val playlist: Playlist, val songCount: Int, val tile: Int) : CarEntry
    /** [tile] picks the color of a main folder. Others have none. */
    data class Folder(val node: FolderNode, val tile: Int? = null) : CarEntry
    data class Track(val song: Song, val folder: String) : CarEntry
    /**
     * Some of the songs of a long list: numbers [from] to [to], counting from 1. [first] and
     * [last] name what it holds, such as two artists, or are null if only the numbers help.
     */
    data class Part(
        val id: String, val from: Int, val to: Int, val first: String?, val last: String?,
    ) : CarEntry
}

/** Songs to play, where to begin, and the folder or playlist they came from, if any. */
data class CarQueue(val songs: List<Song>, val index: Int, val folder: String?, val shuffle: Boolean)

/** Puts folders in the user's own order. Any not in it yet come last, alphabetically. */
fun orderedFolders(selected: Set<String>, order: List<String>): List<String> =
    order.filter { it in selected } + (selected - order.toSet()).sorted()

/** The chosen folders, leaving out any that no longer hold music. */
fun chosenFolders(tree: List<FolderNode>, choices: LibraryChoices): List<FolderNode> =
    orderedFolders(choices.selected, choices.order).mapNotNull(tree::findFolder)

/** Finds the folder for an ID, but only if the user chose it or a folder above it. */
fun findCarFolder(id: String, tree: List<FolderNode>, choices: LibraryChoices): FolderNode? {
    if (!id.startsWith(FOLDER_ID)) return null
    val path = id.removePrefix(FOLDER_ID)
    val allowed = path in choices.selected || isInsideSelected(path, choices.selected)
    return if (allowed) tree.findFolder(path) else null
}

private fun LibraryChoices.isStraightList(path: String) = path in selected && path in flattened

/** The songs listed directly under a folder, in the same order as on the phone. */
private fun songsUnder(node: FolderNode, choices: LibraryChoices): List<Song> =
    if (choices.isStraightList(node.path)) node.allSongs(choices.sorts[node.path] ?: SongSort.FOLDER)
    else node.songs

/**
 * What to list for an ID, or null if there is no such folder.
 *
 * Google decides where the car's own "back to the player" button goes, and it can be small and far
 * from the driver. So when [hasSong] says there is a song to return to, the first tile does the
 * same job.
 */
fun carEntries(
    id: String,
    tree: List<FolderNode>,
    choices: LibraryChoices,
    hasSong: Boolean = false,
): List<CarEntry>? {
    if (id == CAR_ROOT) {
        return listOfNotNull(
            CarEntry.FoldersTab,
            CarEntry.PlaylistsTab.takeIf { choices.playlists.isNotEmpty() },
        )
    }
    if (id == CAR_PLAYLISTS) {
        val index = SongIndex(chosenSongs(tree, choices))
        return choices.playlists.mapIndexed { i, playlist ->
            CarEntry.PlaylistTile(playlist, index.tracks(playlist).size, tile = i)
        }
    }
    if (id.startsWith(PLAYLIST_KEY)) {
        return songsListedIn(id, tree, choices)?.let { inParts(id, it, id) { null } }
    }
    if (id.startsWith(PART_ID)) return partSongs(id, tree, choices)
    if (id == CAR_FOLDERS) {
        val chosen = chosenFolders(tree, choices)
        // Colors go by name, so a folder keeps its color when the order changes.
        val byName = chosen.map { it.path }.sorted()
        val folders = chosen.map { CarEntry.Folder(it, tile = byName.indexOf(it.path)) }
        return if (hasSong) listOf(CarEntry.NowPlaying) + folders else folders
    }
    val node = findCarFolder(id, tree, choices) ?: return null
    val folders = if (choices.isStraightList(node.path)) emptyList() else node.folders
    return folders.map { CarEntry.Folder(it) } +
        inParts(id, songsUnder(node, choices), node.path) { partName(it, node.path, choices) }
}

/** The one item with this ID, for when Android Auto asks about it, or null if it is gone. */
fun carEntry(id: String, tree: List<FolderNode>, choices: LibraryChoices): CarEntry? = when {
    id == CAR_FOLDERS -> CarEntry.FoldersTab
    id == CAR_PLAYLISTS -> CarEntry.PlaylistsTab
    id == CAR_NOW_PLAYING -> CarEntry.NowPlaying
    id.startsWith(PLAYLIST_KEY) -> carEntries(CAR_PLAYLISTS, tree, choices)
        ?.find { it is CarEntry.PlaylistTile && it.playlist.key == id }
    id.startsWith(PART_ID) -> carPart(id, tree, choices)
    isCarSongId(id) -> carQueue(id, tree, choices)
        ?.let { CarEntry.Track(it.songs[it.index], folder = listOfSong(id)) }
    else -> findCarFolder(id, tree, choices)?.let { CarEntry.Folder(it) }
}

/** Lists the songs, or if there are too many for the car, parts to open. [id] is the list's own. */
private fun inParts(
    id: String,
    songs: List<Song>,
    source: String,
    name: (Song) -> String?,
): List<CarEntry> {
    if (songs.size <= MAX_CAR_SONGS) return songs.map { CarEntry.Track(it, source) }
    return partsOf(songs).mapIndexed { i, part ->
        CarEntry.Part(
            id = "$PART_ID$i:$id",
            from = part.first + 1,
            to = part.last + 1,
            first = name(songs[part.first]),
            last = name(songs[part.last]),
        )
    }
}

/** Divides a long list evenly, so there is never a tiny part at the end. */
private fun partsOf(songs: List<Song>): List<IntRange> {
    val count = (songs.size + MAX_CAR_SONGS - 1) / MAX_CAR_SONGS
    return List(count) { i -> songs.size * i / count until songs.size * (i + 1) / count }
}

/** The songs in one part. Each keeps the whole list as its source, so all of it plays. */
private fun partSongs(
    id: String,
    tree: List<FolderNode>,
    choices: LibraryChoices,
): List<CarEntry>? {
    val number = id.removePrefix(PART_ID).substringBefore(':').toIntOrNull() ?: return null
    val source = id.removePrefix(PART_ID).substringAfter(':').removePrefix(FOLDER_ID)
    val songs = songsListedIn(source, tree, choices) ?: return null
    // If songs were just deleted there may be fewer parts than before.
    val part = partsOf(songs).getOrNull(number) ?: return emptyList()
    return songs.slice(part).map { CarEntry.Track(it, source) }
}

/** The description of one part. */
private fun carPart(id: String, tree: List<FolderNode>, choices: LibraryChoices): CarEntry? {
    val list = id.removePrefix(PART_ID).substringAfter(':')
    // A part never holds more parts, so such an ID is not one of ours.
    if (list.startsWith(PART_ID)) return null
    return carEntries(list, tree, choices)?.find { it is CarEntry.Part && it.id == id }
}

/** What to call a song's place in a sorted list, or null if only its number means something. */
private fun partName(song: Song, folder: String, choices: LibraryChoices): String? {
    // Songs beside subfolders are in file name order, which the car does not show.
    if (!choices.isStraightList(folder)) return null
    return when (choices.sorts[folder] ?: SongSort.FOLDER) {
        SongSort.FOLDER -> {
            // The folder just below the main one, or the main one for songs directly in it.
            val below = song.folderPath.removePrefix(folder).trimStart('/').substringBefore('/')
            val path = if (below.isEmpty()) folder else "$folder/$below"
            choices.names[path] ?: path.substringAfterLast('/')
        }
        SongSort.ALBUM -> song.album
        SongSort.ARTIST -> song.artist
        SongSort.TITLE -> song.title.firstLetter()
        SongSort.NEWEST, SongSort.OLDEST -> null
    }
}

private fun String.firstLetter() = trim().take(1).uppercase().ifEmpty { null }

/** Where the song with this ID was listed. See carSongId. */
private fun listOfSong(id: String) = id.removePrefix(SONG_ID).substringAfter(':')

/** The list to play for a song picked in the car, or null if the song is gone. */
fun carQueue(id: String, tree: List<FolderNode>, choices: LibraryChoices): CarQueue? {
    if (!isCarSongId(id)) return null
    val songId = id.removePrefix(SONG_ID).substringBefore(':').toLongOrNull() ?: return null
    val folder = listOfSong(id)
    val songs = songsListedIn(folder, tree, choices) ?: return null
    val index = songs.indexOfFirst { it.id == songId }
    if (index < 0) return null
    // Search results are not a place to come back to, so they have no folder of their own.
    val source = folder.takeUnless { it.startsWith(SEARCH_KEY) }
    return CarQueue(songs, index, source, isShuffled(folder, choices.shuffles))
}

/** The songs behind a folder path, a playlist's key or a search, or null if it is gone. */
private fun songsListedIn(
    source: String,
    tree: List<FolderNode>,
    choices: LibraryChoices,
): List<Song>? = when {
    source.startsWith(SEARCH_KEY) ->
        searchSongs(source.removePrefix(SEARCH_KEY), tree, choices)
    source.startsWith(PLAYLIST_KEY) -> choices.playlists.find { it.key == source }
        ?.let { playlist -> SongIndex(chosenSongs(tree, choices)).tracks(playlist).map { it.song } }
    else -> findCarFolder(carFolderId(source), tree, choices)?.let { songsUnder(it, choices) }
}

/** The list to play for a spoken playlist name, or null if no playlist has that name. */
fun spokenPlaylist(query: String, tree: List<FolderNode>, choices: LibraryChoices): CarQueue? {
    val playlist = playlistNamed(query, choices.playlists) ?: return null
    val songs = songsListedIn(playlist.key, tree, choices).orEmpty()
    if (songs.isEmpty()) return null
    val shuffle = isShuffled(playlist.key, choices.shuffles)
    return CarQueue(songs, if (shuffle) songs.indices.random() else 0, playlist.key, shuffle)
}

/** Every song in the chosen folders. */
fun chosenSongs(tree: List<FolderNode>, choices: LibraryChoices): List<Song> =
    chosenFolders(tree, choices).flatMap { it.allSongs(SongSort.FOLDER) }

/** Search results, with songs whose title matches ahead of those matched by artist or folder. */
fun searchSongs(query: String, tree: List<FolderNode>, choices: LibraryChoices): List<Song> {
    val words = wordsIn(query)
    return songsMatching(query, tree, choices).sortedByDescending { song ->
        words.all { song.title.contains(it, ignoreCase = true) }
    }
}

private fun wordsIn(query: String) = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * Songs for a search or a spoken request such as "play 311". Every word must appear in the song's
 * title, artist, album or folder names, including names the user gave folders.
 */
fun songsMatching(query: String, tree: List<FolderNode>, choices: LibraryChoices): List<Song> {
    val words = wordsIn(query)
    if (words.isEmpty()) return emptyList()
    return chosenSongs(tree, choices).filter { song ->
        // Skips the first part of the path, which is Android's name for the storage.
        val folders = song.folderPath.substringAfter('/', "")
        val ownNames = choices.names.filterKeys { isAtOrInside(song.folderPath, it) }.values
        val text = (listOfNotNull(song.title, song.artist, song.album, folders) + ownNames)
            .joinToString(" ")
        words.all { text.contains(it, ignoreCase = true) }
    }
}
