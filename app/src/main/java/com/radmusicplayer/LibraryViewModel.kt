package com.radmusicplayer

/*
 * Holds what the screens show and remembers the user's choices.
 *
 * Android destroys and rebuilds the screen when, for example, the phone rotates. A ViewModel
 * survives that, so the music list does not have to be loaded again.
 *
 * Each value comes as a pair: a private "_name" that only this class can change, and a public
 * read-only "name" that screens watch. Changes therefore only happen through the functions here.
 */

import android.app.Application
import android.widget.Toast
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class LibraryViewModel(private val app: Application) : AndroidViewModel(app) {
    private val library = MusicLibrary.get(app)
    // SharedPreferences is a small file, private to this app, that keeps settings between runs.
    private val settings = app.settingsFile()
    private val saved = settings.loadLibraryChoices()
    private var loading: Job? = null

    private val _allFolders = MutableStateFlow<List<FolderNode>?>(null)

    /** Every folder on the phone that contains audio, or null while loading. */
    val allFolders: StateFlow<List<FolderNode>?> = _allFolders.asStateFlow()

    private val _selected = MutableStateFlow(saved.selected)

    /** Paths of the folders the user ticked. */
    val selected: StateFlow<Set<String>> = _selected.asStateFlow()

    private val _order = MutableStateFlow(saved.order)

    /** The main folders in the user's own order. See orderedFolders for the rest. */
    val order: StateFlow<List<String>> = _order.asStateFlow()

    private val _flattened = MutableStateFlow(saved.flattened)

    /** Chosen folders shown as one straight list instead of a tree. */
    val flattened: StateFlow<Set<String>> = _flattened.asStateFlow()

    private val _sorts = MutableStateFlow(saved.sorts)

    /** The sort order picked for each folder's straight list. */
    val sorts: StateFlow<Map<String, SongSort>> = _sorts.asStateFlow()

    private val _shuffles = MutableStateFlow(saved.shuffles)

    /** Folders with their own shuffle setting. See isShuffled for how the others are decided. */
    val shuffles: StateFlow<Map<String, Boolean>> = _shuffles.asStateFlow()

    private val _names = MutableStateFlow(saved.names)

    /** The user's own names for folders, by path. */
    val names: StateFlow<Map<String, String>> = _names.asStateFlow()

    private val _skipTimes = MutableStateFlow(settings.loadSkipTimes())
    val skipTimes: StateFlow<SkipTimes> = _skipTimes.asStateFlow()

    private val _autoPlay = MutableStateFlow(settings.loadAutoPlay())
    val autoPlay: StateFlow<AutoPlaySettings> = _autoPlay.asStateFlow()

    private val _backClosesFolders = MutableStateFlow(settings.getBoolean(KEY_BACK_CLOSES, true))

    /** Whether the phone's back button moves up through the folders before leaving the app. */
    val backClosesFolders: StateFlow<Boolean> = _backClosesFolders.asStateFlow()

    fun setBackClosesFolders(on: Boolean) {
        _backClosesFolders.value = on
        settings.edit { putBoolean(KEY_BACK_CLOSES, on) }
    }

    init {
        val store = PlaylistStore.get(app)
        if (store.isUnreadable) {
            store.isUnreadable = false
            Toast.makeText(app, R.string.playlists_unreadable, Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Follows changes to the music. Call when the app comes on screen, once access to music has
     * been allowed. Safe to call repeatedly.
     */
    fun startLoading() {
        if (loading != null) return
        loading = viewModelScope.launch {
            library.state.collect {
                _allFolders.value = it.folders
                if (it.failed) Toast.makeText(app, R.string.library_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Stops following changes while the app is hidden. Otherwise the whole list would be read
     * again for every podcast another app downloads. The folders loaded so far are kept.
     */
    fun stopLoading() {
        loading?.cancel()
        loading = null
    }

    /** Ticks or unticks a folder, and saves the choice. */
    fun toggle(path: String) {
        _selected.update { toggleFolder(path, it) }
        settings.edit { putStringSet(KEY_FOLDERS, _selected.value) }
    }

    /** Changes the order of the main folders, and saves it. */
    fun setOrder(order: List<String>) {
        // Remember folders that are missing right now, such as those on a removed SD card.
        _order.update { old -> order + (old - order.toSet()) }
        settings.saveFolderOrder(_order.value)
    }

    /** Switches a folder between tree and straight list, and saves the choice. */
    fun toggleFlattened(path: String) {
        _flattened.update { if (path in it) it - path else it + path }
        settings.edit { putStringSet(KEY_FLATTENED, _flattened.value) }
    }

    /** Changes how a folder's straight list is sorted, and saves the choice. */
    fun setSort(path: String, sort: SongSort) {
        _sorts.update { it + (path to sort) }
        settings.edit {
            putStringSet(KEY_SORTS, _sorts.value.map { (path, sort) -> "$path=${sort.name}" }.toSet())
        }
    }

    /** Turns shuffle on or off for a folder, and saves the choice. */
    fun toggleFolderShuffle(path: String) {
        _shuffles.update { toggleShuffle(path, it) }
        settings.edit {
            putStringSet(KEY_SHUFFLES, _shuffles.value.map { (path, on) -> "$path=$on" }.toSet())
        }
    }

    /** Changes the name shown for a folder, and saves it. Null goes back to the real name. */
    fun renameFolder(path: String, name: String?) {
        _names.update { if (name == null) it - path else it + (path to name) }
        settings.saveFolderName(path, name)
    }

    fun setSkipTimes(times: SkipTimes) {
        _skipTimes.value = times
        settings.saveSkipTimes(times)
    }

    fun setAutoPlay(choices: AutoPlaySettings) {
        _autoPlay.value = choices
        settings.saveAutoPlay(choices)
    }
}
