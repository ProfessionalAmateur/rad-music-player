package com.radmusicplayer

/*
 * Remembers playback between runs: your place in each folder, and the last list you played.
 *
 * Everything is kept in files private to this app, on the phone.
 */

import android.content.Context
import android.os.Bundle
import android.util.AtomicFile
import androidx.core.content.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** The list that was playing, which song it was on, and how far in. */
class SavedQueue(val items: List<MediaItem>, val index: Int, val positionMs: Long)

private const val EXTRA_FOLDER = "folder"

/** Describes a song to the player. [folder] is where it was played from. */
fun mediaItem(
    id: String,
    title: String?,
    artist: String?,
    album: String?,
    durationMs: Long,
    folder: String?,
): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setDurationMs(durationMs)
            .setExtras(Bundle().apply { putString(EXTRA_FOLDER, folder) })
            .build()
    )
    .build()

fun Song.toMediaItem(folder: String?): MediaItem =
    mediaItem(id.toString(), title, artist, album, durationMs, folder)

/**
 * Where [song] should start when picked from [folder]. If it is already the current song, it
 * carries on; otherwise FolderPlaces.kt explains the rules. Search results have no folder, so
 * their songs start from the beginning.
 */
fun Player.startOf(song: Song, folder: String?, places: FolderPlaces): Long {
    val id = song.id.toString()
    val start =
        if (currentMediaItem?.mediaId == id) currentPosition
        else folder?.let { places.startOf(it, id) } ?: 0
    // A song that already reached its end starts again.
    return positionToRemember(start, song.durationMs) ?: 0
}

/** The song's length. Until the player has opened the file, uses the length from its tags. */
fun Player.knownDuration(): Long =
    duration.takeIf { it != C.TIME_UNSET } ?: currentMediaItem?.mediaMetadata?.durationMs ?: 0

/**
 * Moves to a position in the current song. This names the song as well, because until a song's file
 * has been opened, a player used from the screens ignores requests that give only a position.
 */
fun Player.seekInSong(positionMs: Long) = seekTo(currentMediaItemIndex, positionMs)

/** Where a skip lands, never before the start or past the end of the song. */
fun skipTarget(positionMs: Long, changeMs: Long, durationMs: Long): Long =
    (positionMs + changeMs).coerceIn(0, durationMs.coerceAtLeast(0))

/** Skips within the song, or back if negative. The app, lock screen and car all use this. */
fun Player.skipBy(changeMs: Long) {
    val length = knownDuration()
    if (length > 0) seekInSong(skipTarget(currentPosition, changeMs, length))
}

val MediaItem.folder: String? get() = mediaMetadata.extras?.getString(EXTRA_FOLDER)

class PlaybackMemory(context: Context) {
    private val placesFile = context.getSharedPreferences("folder_places", Context.MODE_PRIVATE)
    private val last = context.getSharedPreferences("last_played", Context.MODE_PRIVATE)

    val places = FolderPlaces(
        read = { folder -> placesFile.getString(folder, null) },
        // Saving null removes the entry.
        write = { folder, value -> placesFile.edit { putString(folder, value) } },
    )

    private val queueFile = AtomicFile(File(context.filesDir, "queue.json"))

    /** Saves which song in the list is current, and exactly how far in. */
    fun saveSpot(index: Int, positionMs: Long) = last.edit {
        putInt("index", index)
        putLong("position", positionMs)
    }

    var repeatMode: Int
        get() = last.getInt("repeat", 0)
        set(value) = last.edit { putInt("repeat", value) }

    var shuffle: Boolean
        get() = last.getBoolean("shuffle", false)
        set(value) = last.edit { putBoolean("shuffle", value) }

    /** Writes the list as JSON, a common text format. Slow enough to keep off the main thread. */
    fun saveQueue(items: List<MediaItem>) {
        val json = JSONArray()
        for (item in items) {
            val about = item.mediaMetadata
            // Values that are null are simply left out by put().
            json.put(
                JSONObject()
                    .put("id", item.mediaId)
                    .put("title", about.title?.toString())
                    .put("artist", about.artist?.toString())
                    .put("album", about.albumTitle?.toString())
                    .put("duration", about.durationMs ?: 0)
                    .put("folder", item.folder)
            )
        }
        // If this fails, music still plays. Only the memory of this list is lost.
        queueFile.writeText(json.toString())
    }

    /** The list from last time, or null if there is none. */
    fun loadQueue(): SavedQueue? {
        val items = try {
            val json = JSONArray(String(queueFile.readFully()))
            List(json.length()) { i ->
                val song = json.getJSONObject(i)
                fun text(name: String) = if (song.has(name)) song.getString(name) else null
                mediaItem(
                    id = song.getString("id"),
                    title = text("title"),
                    artist = text("artist"),
                    album = text("album"),
                    durationMs = song.getLong("duration"),
                    folder = text("folder"),
                )
            }
        } catch (_: IOException) {
            return null
        } catch (_: JSONException) {
            return null
        }
        if (items.isEmpty()) return null
        val index = last.getInt("index", 0).coerceIn(items.indices)
        return SavedQueue(items, index, last.getLong("position", 0))
    }
}
