package com.radmusicplayer

/*
 * Where the app starts. This file asks for access to music and decides which screen to show.
 *
 * The screens use Jetpack Compose: a function marked @Composable describes what should be on
 * screen for the current data. When that data changes, Compose runs the function again and
 * updates the display, so we never change buttons or text by hand.
 */

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource

class MainActivity : ComponentActivity() {
    private val library: LibraryViewModel by viewModels()
    private val player: PlayerViewModel by viewModels()
    private val playlists: PlaylistViewModel by viewModels()
    // Compose watches "mutableStateOf" values and redraws whatever uses them.
    private var canReadMusic by mutableStateOf(false)
    private var wasDenied by mutableStateOf(false)

    private val askForMusic =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            wasDenied = !granted
            updateAccess()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android would tint the area behind the phone's own buttons. Keep it the app's color.
        window.isNavigationBarContrastEnforced = false
        setContent {
            RadTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (canReadMusic) MusicScreens(library, player, playlists) else AccessScreen()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Also catches access being allowed from the phone's Settings app.
        updateAccess()
    }

    override fun onStop() {
        super.onStop()
        library.stopLoading()
    }

    /** Checks whether music access is allowed, and starts loading if so. */
    private fun updateAccess() {
        canReadMusic = isAllowed(Manifest.permission.READ_MEDIA_AUDIO)
        if (canReadMusic) library.startLoading()
    }

    /** Shown until the user allows access to music. */
    @Composable
    private fun AccessScreen() {
        if (wasDenied) {
            // Android stops showing its prompt after repeated refusals, so offer Settings.
            MessageScreen(
                stringResource(R.string.access_denied),
                stringResource(R.string.open_phone_settings),
            ) {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null),
                    )
                )
            }
        } else {
            MessageScreen(
                stringResource(R.string.access_needed),
                stringResource(R.string.allow_access),
            ) { askForMusic.launch(Manifest.permission.READ_MEDIA_AUDIO) }
        }
    }
}

/** Switches between the main screen, driving screen, search, settings and adding songs. */
@Composable
private fun MusicScreens(
    library: LibraryViewModel,
    player: PlayerViewModel,
    playlistModel: PlaylistViewModel,
) {
    val activity = LocalActivity.current
    val allFolders by library.allFolders.collectAsState()
    val selected by library.selected.collectAsState()
    val order by library.order.collectAsState()
    val flattened by library.flattened.collectAsState()
    val playing by player.state.collectAsState()
    val shuffles by library.shuffles.collectAsState()
    val skipTimes by library.skipTimes.collectAsState()
    val autoPlay by library.autoPlay.collectAsState()
    val backClosesFolders by library.backClosesFolders.collectAsState()
    val sorts by library.sorts.collectAsState()
    val names by library.names.collectAsState()
    // "rememberSaveable" keeps the value when the phone is rotated.
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // Whether settings should open at the music folders, further down the list.
    var startAtFolders by rememberSaveable { mutableStateOf(false) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var isOnPlaylists by rememberSaveable { mutableStateOf(false) }
    var openPlaylist by rememberSaveable { mutableStateOf<Long?>(null) }
    var addingTo by rememberSaveable { mutableStateOf<Long?>(null) }

    val playlists by playlistModel.playlists.collectAsState()
    val choices = remember(selected, order, flattened, sorts, shuffles, names) {
        LibraryChoices(selected, order, flattened, sorts, shuffles, names)
    }
    // "lazy" waits until the Playlists tab first asks for it, so the app opens a little sooner.
    val songIndex = remember(allFolders, selected) {
        lazy { allFolders?.let { SongIndex(chosenSongs(it, choices)) } }
    }

    // Runs again whenever one of its inputs changes, so switching a folder's shuffle takes
    // effect at once if music from that folder is playing.
    val folder = playing?.folder
    LaunchedEffect(folder, shuffles) {
        if (folder != null) player.setShuffle(isShuffled(folder, shuffles))
    }

    // Goes up by one for each double tap on the song name, which makes the list scroll again.
    var showRequests by remember { mutableIntStateOf(0) }
    val savedScreens = rememberSaveableStateHolder()
    // Saved so we still know which file it was if the phone rotates during Android's prompt.
    var deletingPath by rememberSaveable { mutableStateOf<String?>(null) }
    val deleteSong = rememberSongDeleter(onDeleted = { id ->
        player.removeSong(id)
        deletingPath?.let(playlistModel::forget)
    })
    val addToPlaylist = rememberPlaylistAdder(playlistModel, playlists)
    val context = LocalContext.current
    val resources = LocalResources.current

    // The long press menu that songs have everywhere. Screens may add more to it.
    fun commonActions(song: Song) = listOf(
        SongAction(R.string.play_next) {
            player.playNext(song)
            val message = resources.getString(R.string.plays_next, song.title)
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        },
        SongAction(R.string.add_to_playlist) { addToPlaylist(song) },
    )
    fun allActions(song: Song) = commonActions(song) +
        SongAction(R.string.delete_from_phone, isDangerous = true) {
            deletingPath = song.path
            deleteSong(song)
        }
    fun play(row: TreeRow.Track) {
        val shuffle = row.folder?.let { isShuffled(it, shuffles) } ?: false
        player.play(row.song, row.queue, row.folder, shuffle)
    }
    // The driving screen shows while Bluetooth audio or Android Auto is connected. Going back leaves
    // it until the next connection. The user can also open it at any time, by sliding left.
    var openedDriving by rememberSaveable { mutableStateOf(false) }
    var leftDriving by rememberSaveable { mutableStateOf(false) }
    val isBluetoothOn = rememberBluetoothConnected(onDisconnected = {
        openedDriving = false
        leftDriving = false
    })
    // Android Auto often plays through its own connection, so Bluetooth alone would miss it.
    // Its start is always a new drive, even if headphones were connected before.
    val isInCar = rememberCarConnected(onChanged = { isConnected ->
        leftDriving = false
        if (!isConnected) openedDriving = false
    })
    val isConnected = isBluetoothOn || isInCar
    // It may have disconnected while the app was closed.
    LaunchedEffect(Unit) { if (!isConnected) leftDriving = false }
    fun leaveDriving() {
        openedDriving = false
        leftDriving = isConnected
    }
    val playerPanel: @Composable () -> Unit = {
        playing?.let {
            PlayerPanel(it, player, skipTimes, onShowSong = {
                // Show the song among the folders, wherever we are now.
                showSearch = false
                leaveDriving()
                isOnPlaylists = false
                player.shouldShowCurrentSong = true
                showRequests++
            })
        }
    }
    val target = playlists.find { it.id == addingTo }
    val renameFolder = rememberFolderRenamer(names, library::renameFolder)

    // Without a song there is nothing to control, so the folders show instead.
    val isDriving = playing != null && (openedDriving || isConnected && !leftDriving)

    // Close settings and search when it opens. They can still be opened from its top bar afterwards,
    // so remember that this was done, also when the phone is rotated. Adding songs to a playlist is
    // left open, or the ticks would be lost. The driving screen then shows once that is done.
    var wasDriving by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isDriving) {
        if (isDriving && !wasDriving) {
            showSettings = false
            showSearch = false
        }
        wasDriving = isDriving
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            allFolders = allFolders,
            selected = selected,
            onToggle = library::toggle,
            skipTimes = skipTimes,
            onSkipTimes = library::setSkipTimes,
            autoPlay = autoPlay,
            onAutoPlay = library::setAutoPlay,
            backClosesFolders = backClosesFolders,
            onBackClosesFolders = library::setBackClosesFolders,
            startAtFolders = startAtFolders,
            onBack = { showSettings = false },
        )
    } else if (target != null) {
        SongPicker(
            playlist = target,
            folders = remember(allFolders, choices) { chosenFolders(allFolders.orEmpty(), choices) },
            names = names,
            onAdd = { songs ->
                playlistModel.change(target.id) { it.with(songs.map(Song::toPlaylistSong)) }
                addingTo = null
            },
            onBack = { addingTo = null },
        )
    } else if (showSearch) {
        BackHandler { showSearch = false }
        SearchScreen(
            allFolders = allFolders,
            choices = choices,
            playingId = playing?.songId,
            onPlay = ::play,
            songActions = ::allActions,
            onBack = { showSearch = false },
            playerPanel = playerPanel,
        )
    } else {
        DrivingPager(
            isDriving = isDriving,
            canSwipe = playing != null,
            onSwiped = { toDriving -> if (toDriving) openedDriving = true else leaveDriving() },
        ) { showDriving ->
            val song = playing
            if (showDriving) {
                if (song == null) return@DrivingPager
                BackHandler(enabled = isDriving, onBack = ::leaveDriving)
                val songFolders = remember(allFolders) { allFolders.orEmpty().songFolders() }
                DrivingScreen(song, player, skipTimes, topBar = {
                    MainTopBar(
                        playingFolder = songFolders[song.songId],
                        selected = selected,
                        names = names,
                        onSearch = { showSearch = true },
                        onOpenSettings = {
                            startAtFolders = false
                            showSettings = true
                        },
                    )
                })
                return@DrivingPager
            }
            // Keeps open folders and the scroll position while the user visits Settings.
            savedScreens.SaveableStateProvider("library") {
                LibraryScreen(
                    allFolders = allFolders,
                    choices = choices,
                    onReorder = library::setOrder,
                    onRename = renameFolder,
                    onSort = library::setSort,
                    onToggleFlattened = library::toggleFlattened,
                    onOpenSettings = {
                        startAtFolders = false
                        showSettings = true
                    },
                    onChooseFolders = {
                        startAtFolders = true
                        showSettings = true
                    },
                    playingId = playing?.songId,
                    onToggleShuffle = library::toggleFolderShuffle,
                    onPlay = ::play,
                    songActions = ::allActions,
                    onSearch = { showSearch = true },
                    isOnPlaylists = isOnPlaylists,
                    onTab = { isOnPlaylists = it },
                    playlistsTab = {
                        PlaylistsTab(
                            model = playlistModel,
                            playlists = playlists,
                            index = songIndex.value,
                            openId = openPlaylist,
                            onOpen = { openPlaylist = it },
                            playing = playing,
                            shuffles = shuffles,
                            onToggleShuffle = library::toggleFolderShuffle,
                            onPlay = ::play,
                            onAddSongs = { addingTo = it.id },
                            // Without "delete from phone", which is too easy to mix up with "remove".
                            songActions = ::commonActions,
                        )
                    },
                    showRequests = showRequests,
                    backClosesFolders = backClosesFolders,
                    isMusicPlaying = playing?.isPlaying == true,
                    onCloseApp = {
                        player.stopMusic()
                        activity?.finishAndRemoveTask()
                    },
                    shouldShowPlaying = { player.shouldShowCurrentSong },
                    onPlayingShown = { player.shouldShowCurrentSong = false },
                    playerPanel = playerPanel,
                )
            }
        }
    }
}
