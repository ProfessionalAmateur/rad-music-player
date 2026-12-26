package com.radmusicplayer

/*
 * Decides where a song starts when you tap it.
 *
 * Each folder remembers one thing: the last song played in it, and how far in. So:
 * - Changing songs within a folder replaces that folder's memory, and the song you left
 *   starts from the beginning next time.
 * - Playing something in another folder leaves the first folder's memory alone, and its song
 *   resumes when you come back to it.
 */

/** How close to the start or end counts as "not started" or "finished". */
private const val EDGE_MS = 5_000L

/** The place worth remembering in a song, or null if it has barely started or is finished. */
fun positionToRemember(positionMs: Long, durationMs: Long): Long? = when {
    positionMs < EDGE_MS -> null
    durationMs > 0 && positionMs > durationMs - EDGE_MS -> null
    else -> positionMs
}

/**
 * [read] and [write] do the actual storing, as one short text per folder. Passing them in lets
 * the app use a settings file while the tests use a simple map.
 */
class FolderPlaces(
    private val read: (folder: String) -> String?,
    private val write: (folder: String, value: String?) -> Unit,
) {
    /** Replaces whatever [folder] remembered, even when there is no place worth keeping. */
    fun save(folder: String, songId: String, positionMs: Long, durationMs: Long) {
        val place = positionToRemember(positionMs, durationMs)
        write(folder, place?.let { "$songId:$it" })
    }

    /** Where to start this song: its remembered place, or zero for the beginning. */
    fun startOf(folder: String, songId: String): Long {
        val saved = read(folder) ?: return 0
        if (saved.substringBefore(':') != songId) return 0
        return saved.substringAfter(':').toLongOrNull() ?: 0
    }
}
