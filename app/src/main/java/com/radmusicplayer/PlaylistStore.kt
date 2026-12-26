package com.radmusicplayer

/*
 * Saves playlists in a file private to this app, and turns them into text and back.
 *
 * Exporting writes the same text to a file the user picks, so a backup can be kept anywhere.
 */

import android.content.Context
import android.util.AtomicFile
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

private const val FORMAT_VERSION = 1

class PlaylistStore @VisibleForTesting constructor(
    private val file: File,
    private val onSaveFailed: () -> Unit,
) {
    // AtomicFile keeps the old copy until the new one is complete, so a crash cannot damage it.
    private val safeFile = AtomicFile(file)

    // One save at a time, so the newest always wins.
    private val saving = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

    /** True if there were saved playlists that could not be read. Set back once the user knows. */
    @Volatile
    var isUnreadable = false

    private val _playlists = MutableStateFlow(load())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()

    /** Applies a change and saves the result. */
    fun update(change: (List<Playlist>) -> List<Playlist>) {
        _playlists.update(change)
        saving.launch { if (!save(_playlists.value)) onSaveFailed() }
    }

    private fun load(): List<Playlist> {
        val text = try {
            String(safeFile.readFully())
        } catch (_: FileNotFoundException) {
            return emptyList() // There is no file until the first playlist is made.
        } catch (_: IOException) {
            return setAside()
        }
        return try {
            playlistsFromText(text)
        } catch (_: JSONException) {
            setAside()
        }
    }

    /**
     * Keeps the unreadable file under another name, because the next save would replace it.
     * Renaming works even when storage is full, unlike making a copy.
     */
    private fun setAside(): List<Playlist> {
        file.renameTo(File(file.path + ".damaged"))
        isUnreadable = true
        return emptyList()
    }

    /** Returns whether it worked. If not, the file still holds the previous version. */
    private fun save(playlists: List<Playlist>): Boolean {
        val stream = try {
            safeFile.startWrite()
        } catch (_: IOException) {
            return false // For example, storage is full.
        }
        return try {
            stream.write(playlistsToText(playlists).toByteArray())
            safeFile.finishWrite(stream)
            true
        } catch (_: IOException) {
            safeFile.failWrite(stream)
            false
        }
    }

    companion object {
        @Volatile
        private var shared: PlaylistStore? = null

        /** The one store used by both the screens and the car, so they always agree. */
        fun get(context: Context): PlaylistStore = shared ?: synchronized(this) {
            shared ?: create(context.applicationContext).also { shared = it }
        }

        private fun create(app: Context) =
            PlaylistStore(File(app.filesDir, "playlists.json")) {
                // Saving happens in the background, but messages must come from the main thread.
                app.mainExecutor.execute {
                    Toast.makeText(app, R.string.playlists_not_saved, Toast.LENGTH_LONG).show()
                }
            }
    }
}

/** Writes playlists as JSON, a common text format that people can read too. */
fun playlistsToText(playlists: List<Playlist>): String {
    val list = JSONArray()
    for (playlist in playlists) {
        val songs = JSONArray()
        for (song in playlist.songs) {
            // A missing artist is simply left out by put().
            songs.put(
                JSONObject().put("path", song.path).put("title", song.title).put("artist", song.artist)
            )
        }
        list.put(JSONObject().put("id", playlist.id).put("name", playlist.name).put("songs", songs))
    }
    return JSONObject()
        .put("app", "Rad Music Player")
        .put("version", FORMAT_VERSION)
        .put("playlists", list)
        .toString(2)
}

/** Reads playlists back. Throws JSONException if the text is something else. */
fun playlistsFromText(text: String): List<Playlist> {
    val file = JSONObject(text)
    if (file.getInt("version") > FORMAT_VERSION) throw JSONException("Made by a newer version")
    val list = file.getJSONArray("playlists")
    return List(list.length()) { i ->
        val playlist = list.getJSONObject(i)
        val songs = playlist.getJSONArray("songs")
        Playlist(
            id = playlist.getLong("id"),
            name = playlist.getString("name"),
            songs = List(songs.length()) { j ->
                val song = songs.getJSONObject(j)
                PlaylistSong(
                    path = song.getString("path"),
                    title = song.getString("title"),
                    artist = if (song.has("artist")) song.getString("artist") else null,
                )
            },
        )
    }
}
