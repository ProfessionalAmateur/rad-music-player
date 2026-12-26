package com.radmusicplayer

/*
 * What a playlist is, and the rules for changing one. This is plain logic, tested in
 * PlaylistTest.kt. PlaylistStore.kt saves playlists, and PlaylistScreens.kt draws them.
 */

import kotlin.random.Random

/**
 * A song in a playlist. Android can give a file a new ID, for example after a phone reset, so
 * this remembers where the file is instead. The title helps find a file that was moved.
 */
data class PlaylistSong(val path: String, val title: String, val artist: String?)

data class Playlist(val id: Long, val name: String, val songs: List<PlaylistSong>) {
    /**
     * Playlists use this wherever a folder path is expected, so shuffle settings and "continue
     * where I left off" work for them in the same way.
     */
    val key: String get() = PLAYLIST_KEY + id
}

const val PLAYLIST_KEY = "playlist:"

/** Where a song's file is, such as "external_primary/Music/Rock/song.mp3". */
val Song.path: String get() = "$folderPath/$fileName"

fun Song.toPlaylistSong() = PlaylistSong(path, title, artist)

/** A playlist entry together with the file it was matched to. */
data class PlaylistTrack(val entry: PlaylistSong, val song: Song)

/** Quickly finds the files for playlist entries. */
class SongIndex(songs: List<Song>) {
    private val byPath = songs.associateBy { it.path }
    // An SD card can get a new name when moved to another phone, so also match without it.
    private val byShortPath = songs.groupBy { withoutStorage(it.path) }
    private val byFile = songs.groupBy { it.fileName to it.title }

    /** The exact file, or else the only file that could be the same one after a move. */
    private fun find(entry: PlaylistSong): Song? =
        byPath[entry.path]
            ?: byShortPath[withoutStorage(entry.path)]?.singleOrNull()
            ?: byFile[entry.path.substringAfterLast('/') to entry.title]?.singleOrNull()

    /** The playlist's songs that are on the phone and inside the chosen folders. */
    fun tracks(playlist: Playlist): List<PlaylistTrack> = playlist.songs
        .mapNotNull { entry -> find(entry)?.let { PlaylistTrack(entry, it) } }
        .distinctBy { it.song.id }

    private fun withoutStorage(path: String) = path.substringAfter('/')
}

/** Adds songs at the end, leaving out any that are already there. */
fun Playlist.with(added: List<PlaylistSong>): Playlist =
    copy(songs = (songs + added).distinctBy { it.path })

fun Playlist.without(path: String): Playlist = copy(songs = songs.filterNot { it.path == path })

/** Swaps two songs, which is how "move up" and "move down" work. */
fun Playlist.swapped(first: PlaylistSong, second: PlaylistSong): Playlist = copy(
    songs = songs.map {
        when (it) {
            first -> second
            second -> first
            else -> it
        }
    }
)

/** Adds a number if the name is taken, such as "Gym (2)". */
fun uniqueName(wanted: String, taken: Collection<String>): String {
    fun isTaken(name: String) = taken.any { it.equals(name, ignoreCase = true) }
    if (!isTaken(wanted)) return wanted
    return generateSequence(2) { it + 1 }.map { "$wanted ($it)" }.first { !isTaken(it) }
}

/** An ID no other playlist has. IDs are not reused, so a new playlist never inherits settings. */
fun newPlaylistId(existing: List<Playlist>): Long =
    generateSequence { Random.nextLong(1, Long.MAX_VALUE) }.first { id -> existing.none { it.id == id } }

/**
 * Adds imported playlists next to the existing ones. Nothing is overwritten: an exact copy is
 * skipped, and a different playlist with the same name gets a number.
 */
fun mergeImported(existing: List<Playlist>, imported: List<Playlist>): List<Playlist> =
    imported.fold(existing) { all, new ->
        val isCopy = all.any { old ->
            old.name == new.name && old.songs.map { it.path } == new.songs.map { it.path }
        }
        if (isCopy) all
        else all + new.copy(id = newPlaylistId(all), name = uniqueName(new.name, all.map { it.name }))
    }

/** Finds the playlist for a spoken request such as "my gym playlist". */
fun playlistNamed(query: String, playlists: List<Playlist>): Playlist? {
    fun simplify(text: String) = text.lowercase().split(Regex("\\s+"))
        .filterNot { it.isEmpty() || it in setOf("my", "the", "playlist") }
    val wanted = simplify(query)
    if (wanted.isEmpty()) return null
    return playlists.find { simplify(it.name) == wanted }
}

/**
 * The new shuffle order after a song is inserted right after the [current] one. Without this,
 * "play next" would land somewhere random while shuffle is on.
 */
fun orderAfterInsert(order: List<Int>, current: Int): List<Int> = order.flatMap { index ->
    // Songs after the new one move down by one place in the list.
    val moved = if (index > current) index + 1 else index
    if (index == current) listOf(moved, current + 1) else listOf(moved)
}
