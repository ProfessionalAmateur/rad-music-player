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
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch

class LibraryViewModel(private val app: Application) : AndroidViewModel(app) {
    private val library = MusicLibrary.get(app)
    // SharedPreferences is a small file, private to this app, that keeps settings between runs.
    private val settings = app.settingsFile()
    private var loading: Job? = null

    private val _allFolders = MutableStateFlow<List<FolderNode>?>(null)

    /** Every folder on the phone that contains audio, or null while loading. */
    val allFolders: StateFlow<List<FolderNode>?> = _allFolders.asStateFlow()

    private val _choices = MutableStateFlow(settings.loadLibraryChoices())

    /** Everything the user chose about folders. LibrarySettings.kt loads and saves it. */
    val choices: StateFlow<LibraryChoices> = _choices.asStateFlow()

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
     * Follows changes to the music, and looks for new files. Call when the app comes on screen, once access to music has
     * been allowed. Safe to call repeatedly.
     */
    fun startLoading() {
        if (loading != null) return
        loading = viewModelScope.launch {
            launch { library.keepLookingForFiles { _choices.value.selected } }
            library.state.collect {
                _allFolders.value = it.folders
                if (it.failed) Toast.makeText(app, R.string.library_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    /**
     * Stops doing that while the app is hidden. Otherwise the whole list would be read
     * again for every podcast another app downloads. The folders loaded so far are kept.
     */
    fun stopLoading() {
        loading?.cancel()
        loading = null
    }

    // "updateAndGet" makes a changed copy of the choices, shows it, and hands it back for saving.

    /** Ticks or unticks a folder, and saves the choice. */
    fun toggle(path: String) = settings.saveSelected(
        _choices.updateAndGet { it.copy(selected = toggleFolder(path, it.selected)) }.selected
    )

    /** Changes the order of the main folders, and saves it. */
    fun setOrder(order: List<String>) = settings.saveFolderOrder(
        // Remember folders that are missing right now, such as those on a removed SD card.
        _choices.updateAndGet { it.copy(order = order + (it.order - order.toSet())) }.order
    )

    /** Switches a folder between tree and straight list, and saves the choice. */
    fun toggleFlattened(path: String) = settings.saveFlattened(
        _choices.updateAndGet {
            it.copy(flattened = if (path in it.flattened) it.flattened - path else it.flattened + path)
        }.flattened
    )

    /** Changes how a folder's straight list is sorted, and saves the choice. */
    fun setSort(path: String, sort: SongSort) = settings.saveSorts(
        _choices.updateAndGet { it.copy(sorts = it.sorts + (path to sort)) }.sorts
    )

    /** Turns shuffle on or off for a folder, and saves the choice. */
    fun toggleFolderShuffle(path: String) = settings.saveShuffles(
        _choices.updateAndGet { it.copy(shuffles = toggleShuffle(path, it.shuffles)) }.shuffles
    )

    /** Changes the name shown for a folder, and saves it. Null goes back to the real name. */
    fun renameFolder(path: String, name: String?) {
        _choices.update {
            it.copy(names = if (name == null) it.names - path else it.names + (path to name))
        }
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
