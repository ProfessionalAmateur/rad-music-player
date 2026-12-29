package com.radmusicplayer

/*
 * Loads and saves the choices the user made about folders. The phone screens and Android Auto both
 * use this, so the car shows the same folders in the same order.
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

/** Only the ticked folders, for when the rest is not needed. */
fun SharedPreferences.loadSelected(): Set<String> =
    getStringSet(KEY_FOLDERS, null).orEmpty().toSet()

fun SharedPreferences.loadLibraryChoices(): LibraryChoices {
    fun texts(key: String) = getStringSet(key, null).orEmpty().toSet()
    return LibraryChoices(
        selected = loadSelected(),
        // Text sets have no order, so this is one text with a folder on each line.
        order = getString(KEY_ORDER, null)?.lines().orEmpty(),
        flattened = texts(KEY_FLATTENED),
        sorts = sortsFromTexts(texts(KEY_SORTS)),
        shuffles = shufflesFromTexts(texts(KEY_SHUFFLES)),
        names = all.entries.mapNotNull { (key, value) ->
            if (key.startsWith(NAME_PREFIX) && value is String) key.removePrefix(NAME_PREFIX) to value
            else null
        }.toMap(),
    )
}

// Sort orders and shuffle settings are saved as one text for each folder, such as
// "external_primary/Music=ALBUM" or "external_primary/Music=true".

fun sortsToTexts(sorts: Map<String, SongSort>): Set<String> =
    sorts.map { (path, sort) -> "$path=${sort.name}" }.toSet()

fun sortsFromTexts(texts: Set<String>): Map<String, SongSort> = texts.mapNotNull { text ->
    val sort = SongSort.entries.find { it.name == text.substringAfterLast('=') }
    sort?.let { text.substringBeforeLast('=') to it }
}.toMap()

fun shufflesToTexts(shuffles: Map<String, Boolean>): Set<String> =
    shuffles.map { (path, isOn) -> "$path=$isOn" }.toSet()

fun shufflesFromTexts(texts: Set<String>): Map<String, Boolean> = texts.associate {
    it.substringBeforeLast('=') to it.substringAfterLast('=').toBoolean()
}

fun SharedPreferences.saveSelected(paths: Set<String>) = edit { putStringSet(KEY_FOLDERS, paths) }

fun SharedPreferences.saveFlattened(paths: Set<String>) = edit { putStringSet(KEY_FLATTENED, paths) }

fun SharedPreferences.saveSorts(sorts: Map<String, SongSort>) =
    edit { putStringSet(KEY_SORTS, sortsToTexts(sorts)) }

fun SharedPreferences.saveShuffles(shuffles: Map<String, Boolean>) =
    edit { putStringSet(KEY_SHUFFLES, shufflesToTexts(shuffles)) }

/** Saves the order of the main folders. */
fun SharedPreferences.saveFolderOrder(order: List<String>) =
    edit { putString(KEY_ORDER, order.joinToString("\n")) }

/** Saves a folder's display name. Null removes it. */
fun SharedPreferences.saveFolderName(path: String, name: String?) =
    edit { putString(NAME_PREFIX + path, name) }
