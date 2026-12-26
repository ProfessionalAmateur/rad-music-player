package com.radmusicplayer

/*
 * Carries out what the user does with playlists on screen, including export and import.
 */

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import java.io.IOException

/** Far larger than any real backup, so a wrongly picked video cannot fill the memory. */
private const val MAX_IMPORT_BYTES = 10_000_000

class PlaylistViewModel(private val app: Application) : AndroidViewModel(app) {
    private val store = PlaylistStore.get(app)
    val playlists: StateFlow<List<Playlist>> = store.playlists

    /** Makes a playlist, optionally with its first songs, and returns its ID. */
    fun create(name: String, songs: List<PlaylistSong> = emptyList()): Long {
        val id = newPlaylistId(playlists.value)
        store.update { all -> all + Playlist(id, uniqueName(name, all.map { it.name }), songs) }
        return id
    }

    fun rename(id: Long, name: String) = store.update { all ->
        val others = all.filterNot { it.id == id }.map { it.name }
        all.map { if (it.id == id) it.copy(name = uniqueName(name, others)) else it }
    }

    /** Deletes only the list. The song files are not touched. */
    fun delete(id: Long) = store.update { all -> all.filterNot { it.id == id } }

    fun change(id: Long, edit: (Playlist) -> Playlist) =
        store.update { all -> all.map { if (it.id == id) edit(it) else it } }

    /** Adds one song and says what happened. */
    fun add(id: Long, song: Song) {
        val playlist = playlists.value.find { it.id == id } ?: return
        val isThere = playlist.songs.any { it.path == song.path }
        change(id) { it.with(listOf(song.toPlaylistSong())) }
        show(app.getString(if (isThere) R.string.already_in else R.string.added_to, playlist.name))
    }

    /** Takes a song out of every playlist, after its file was deleted from the phone. */
    fun forget(path: String) = store.update { all -> all.map { it.without(path) } }

    fun export(file: Uri) = viewModelScope.launch {
        val all = playlists.value
        val worked = withContext(Dispatchers.IO) {
            try {
                // "wt" replaces what was in the file, instead of leaving part of it at the end.
                app.contentResolver.openOutputStream(file, "wt")
                    ?.use { it.write(playlistsToText(all).toByteArray()) } != null
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
        show(
            if (worked) app.resources.getQuantityString(R.plurals.exported, all.size, all.size)
            else app.getString(R.string.export_failed)
        )
    }

    fun import(file: Uri) = viewModelScope.launch {
        val imported = withContext(Dispatchers.IO) {
            try {
                app.contentResolver.openInputStream(file)
                    ?.use { playlistsFromText(String(it.readNBytes(MAX_IMPORT_BYTES))) }
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: JSONException) {
                null
            }
        }
        if (imported == null) {
            show(app.getString(R.string.import_failed))
            return@launch
        }
        val before = playlists.value.size
        store.update { mergeImported(it, imported) }
        val added = playlists.value.size - before
        show(app.resources.getQuantityString(R.plurals.imported, added, added))
    }

    private fun show(message: String) = Toast.makeText(app, message, Toast.LENGTH_SHORT).show()
}
