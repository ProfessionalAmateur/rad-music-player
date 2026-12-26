package com.radmusicplayer

/*
 * Reads the choices the user made about folders. The phone screens and Android Auto both use
 * this, so the car shows the same folders in the same order.
 */

import android.content.SharedPreferences
import androidx.core.content.edit

// Names used in the settings file. Renaming one would lose the user's saved choice.
const val KEY_SHUFFLES = "folder_shuffles"
const val KEY_SORTS = "folder_sorts"
const val KEY_FLATTENED = "flattened_folders"
const val KEY_FOLDERS = "music_folders"
const val KEY_ORDER = "folder_order"

/** Whether the phone's back button closes the current folder. */
const val KEY_BACK_CLOSES = "back_closes_folders"

/** Each display name has its own entry: this, followed by the folder's path. */
private const val NAME_PREFIX = "folder_name:"

/**
 * Whether a change to this setting alters the lists shown in the car. Shuffle does not: it is
 * looked up when a song is picked. null means that everything was cleared.
 */
fun changesCarLists(key: String?): Boolean =
    key == null || key in setOf(KEY_FOLDERS, KEY_ORDER, KEY_FLATTENED, KEY_SORTS) ||
        key.startsWith(NAME_PREFIX)

data class LibraryChoices(
    /** Paths of the folders the user ticked. */
    val selected: Set<String> = emptySet(),
    /** Main folders in the order the user dragged them into. Empty until they do. */
    val order: List<String> = emptyList(),
    /** Chosen folders shown as one straight list instead of a tree. */
    val flattened: Set<String> = emptySet(),
    /** The sort order picked for each straight list. */
    val sorts: Map<String, SongSort> = emptyMap(),
    /** Folders with their own shuffle setting. */
    val shuffles: Map<String, Boolean> = emptyMap(),
    /** The user's own names for folders. See FolderNames.kt. */
    val names: Map<String, String> = emptyMap(),
    /** Kept in their own file, so loadLibraryChoices leaves this empty. */
    val playlists: List<Playlist> = emptyList(),
)

fun SharedPreferences.loadLibraryChoices(): LibraryChoices {
    fun texts(key: String) = getStringSet(key, null).orEmpty().toSet()
    return LibraryChoices(
        selected = texts(KEY_FOLDERS),
        // Text sets have no order, so this is one text with a folder on each line.
        order = getString(KEY_ORDER, null)?.lines().orEmpty(),
        flattened = texts(KEY_FLATTENED),
        // Saved as one text entry per folder, such as "external_primary/Music=ALBUM".
        sorts = texts(KEY_SORTS).mapNotNull { entry ->
            val sort = SongSort.entries.find { it.name == entry.substringAfterLast('=') }
            sort?.let { entry.substringBeforeLast('=') to it }
        }.toMap(),
        // Saved the same way, such as "external_primary/Music=true".
        shuffles = texts(KEY_SHUFFLES).associate {
            it.substringBeforeLast('=') to it.substringAfterLast('=').toBoolean()
        },
        names = all.entries.mapNotNull { (key, value) ->
            if (key.startsWith(NAME_PREFIX) && value is String) key.removePrefix(NAME_PREFIX) to value
            else null
        }.toMap(),
    )
}

/** Saves the order of the main folders. */
fun SharedPreferences.saveFolderOrder(order: List<String>) =
    edit { putString(KEY_ORDER, order.joinToString("\n")) }

/** Saves a folder's display name. Null removes it. */
fun SharedPreferences.saveFolderName(path: String, name: String?) =
    edit { putString(NAME_PREFIX + path, name) }
