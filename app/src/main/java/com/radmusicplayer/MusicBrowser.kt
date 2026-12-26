package com.radmusicplayer

/*
 * Answers requests that reach PlaybackService from outside: Android Auto asking for folders and
 * songs, the extra skip buttons, and the app's own screens asking to play a list.
 */

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The player already has commands for the short skips. The long ones are our own.
val LONG_SKIP_BACK = SessionCommand("com.radmusicplayer.LONG_SKIP_BACK", Bundle.EMPTY)
val LONG_SKIP_FORWARD = SessionCommand("com.radmusicplayer.LONG_SKIP_FORWARD", Bundle.EMPTY)

/** Sent by the app's screens, with a song. */
val PLAY_NEXT = SessionCommand("com.radmusicplayer.PLAY_NEXT", Bundle.EMPTY)

/** Sent by our own screens when the user closes the app. */
val CLOSE = SessionCommand("com.radmusicplayer.CLOSE", Bundle.EMPTY)

/** Tiles for playlists, in a different order so they do not look like the folders. */
private val PLAYLIST_TILES = listOf(
    R.drawable.car_playlist_teal,
    R.drawable.car_playlist_purple,
    R.drawable.car_playlist_gold,
    R.drawable.car_playlist_red,
    R.drawable.car_playlist_orange,
    R.drawable.car_playlist_blue,
)

/** Colored tiles for the chosen folders. With more folders than colors, they start over. */
private val FOLDER_TILES = listOf(
    R.drawable.car_folder_orange,
    R.drawable.car_folder_blue,
    R.drawable.car_folder_teal,
    R.drawable.car_folder_purple,
    R.drawable.car_folder_gold,
    R.drawable.car_folder_red,
)

@OptIn(UnstableApi::class)
class MusicBrowser(
    private val context: Context,
    private val scope: CoroutineScope,
    private val player: Player,
    private val memory: PlaybackMemory,
    private val settings: SharedPreferences,
    private val playlists: StateFlow<List<Playlist>>,
    private val restoring: Job,
    private val onCarConnected: () -> Unit,
    private val playNext: (MediaItem) -> Unit,
    private val close: () -> Unit,
) : MediaLibrarySession.Callback {
    private val tree = MutableStateFlow<List<FolderNode>?>(null)
    private var loading: Job? = null

    /** The lists a car has opened, so it can be told when they change. */
    private val openedLists = mutableSetOf<String>()

    /**
     * Decides which apps may connect. This app, Android Auto and trusted parts of Android, such
     * as the lock screen, may. Any other app is turned away, because even limited access would
     * show it the names of songs and folders.
     */
    override fun onConnectAsync(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<ConnectionResult> {
        if (!controller.isTrusted && !isAndroidAuto(session, controller)) {
            return Futures.immediateFuture(ConnectionResult.reject())
        }
        val result = AcceptedResultBuilder(session, controller)
            .setAvailablePlayerCommands(ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setAvailableSessionCommands(
                ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                    .add(LONG_SKIP_BACK)
                    .add(LONG_SKIP_FORWARD)
                    .add(PLAY_NEXT)
                    .add(CLOSE)
                    .build()
            )
            .build()
        // Our own screens may press play as soon as they connect, so let them in only once the
        // list from last time is back. Others can connect right away.
        if (controller.packageName != context.packageName) return Futures.immediateFuture(result)
        val answer = SettableFuture.create<ConnectionResult>()
        restoring.invokeOnCompletion { answer.set(result) }
        return answer
    }

    /** Media3 looks only at the app's name, so also check that the name is not made up. */
    private fun isAndroidAuto(session: MediaSession, controller: MediaSession.ControllerInfo) =
        session.isAutoCompanionController(controller) && controller.isPackageNameVerified

    override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
        if (isAndroidAuto(session, controller)) onCarConnected()
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> {
        if (customCommand.customAction == PLAY_NEXT.customAction) {
            playNext(MediaItem.fromBundle(args, MediaLibraryInfo.INTERFACE_VERSION))
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        if (customCommand.customAction == CLOSE.customAction) {
            close()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
        val seconds = settings.loadSkipTimes().long
        val changeMs = when (customCommand.customAction) {
            LONG_SKIP_BACK.customAction -> -seconds * 1_000L
            LONG_SKIP_FORWARD.customAction -> seconds * 1_000L
            else -> return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
        val length = player.knownDuration()
        if (length > 0) {
            player.seekTo(skipTarget(player.currentPosition, changeMs, length))
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    // Browsing: Android Auto asks for the root, then for the children of each folder opened.

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        startLoading(session)
        val answer = LibraryParams.Builder().setExtras(LIST_STYLE).build()
        return Futures.immediateFuture(LibraryResult.ofItem(rootItem(), answer))
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
        val tree = loadedTree(session)
        val choices = loadChoices()
        // The player may only be used from the main thread, so ask it before switching.
        val hasSong = player.currentMediaItem != null
        val entries = withContext(Dispatchers.Default) {
            carEntries(parentId, tree, choices, hasSong)
        }
        if (entries == null) {
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        } else {
            openedLists += parentId
            // Headings only help when a folder holds both kinds of item.
            val headings = entries.any { it is CarEntry.Folder } &&
                entries.any { it is CarEntry.Track || it is CarEntry.Part }
            val items = entries.onPage(page, pageSize).map { describe(it, choices, headings) }
            LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
        }
    }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> = answer {
        val tree = loadedTree(session)
        val choices = loadChoices()
        val item = when {
            mediaId == CAR_ROOT -> rootItem()
            mediaId == CAR_FOLDERS -> describe(CarEntry.FoldersTab, choices)
            mediaId == CAR_PLAYLISTS -> describe(CarEntry.PlaylistsTab, choices)
            mediaId.startsWith(PLAYLIST_KEY) -> carEntries(CAR_PLAYLISTS, tree, choices)
                ?.find { it is CarEntry.PlaylistTile && it.playlist.key == mediaId }
                ?.let { describe(it, choices) }
            mediaId == CAR_NOW_PLAYING -> describe(CarEntry.NowPlaying, choices)
            isCarPartId(mediaId) -> carPart(mediaId, tree, choices)?.let { describe(it, choices) }
            isCarSongId(mediaId) -> carQueue(mediaId, tree, choices)
                ?.let { queue ->
                    val source = mediaId.substringAfter(':').substringAfter(':')
                    describe(CarEntry.Track(queue.songs[queue.index], source), choices)
                }
            else -> findCarFolder(mediaId, tree, choices)?.let { describe(CarEntry.Folder(it), choices) }
        }
        if (item == null) LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        else LibraryResult.ofItem(item, null)
    }

    // Searching: the car sends the words first, then asks for the results once told they are ready.

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = answer {
        val count = findSongs(session, query).size
        session.notifySearchResultChanged(browser, query, count, params)
        LibraryResult.ofVoid()
    }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = answer {
        val choices = loadChoices()
        val items = findSongs(session, query)
            .onPage(page, pageSize)
            .map { describe(CarEntry.Track(it, carSearchKey(query)), choices) }
        LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
    }

    private suspend fun findSongs(session: MediaLibrarySession, query: String): List<Song> {
        val tree = loadedTree(session)
        val choices = loadChoices()
        return withContext(Dispatchers.Default) { searchSongs(query, tree, choices) }
    }

    /** A long list may be requested in pages. Long avoids overflow for a huge page size. */
    private fun <T> List<T>.onPage(page: Int, pageSize: Int): List<T> =
        drop((page.toLong() * pageSize).coerceAtMost(size.toLong()).toInt()).take(pageSize)

    private fun loadChoices() = settings.loadLibraryChoices().copy(playlists = playlists.value)

    /** Tells the car to ask again, after files or settings changed. */
    fun refresh(session: MediaLibrarySession) {
        openedLists.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
    }

    /** Updates the name on the Now playing tile. */
    fun songChanged(session: MediaLibrarySession) {
        if (CAR_FOLDERS in openedLists) {
            session.notifyChildrenChanged(CAR_FOLDERS, Int.MAX_VALUE, null)
        }
    }

    private fun startLoading(session: MediaLibrarySession) {
        if (loading != null || !context.isAllowed(Manifest.permission.READ_MEDIA_AUDIO)) return
        loading = scope.launch {
            MusicLibrary.get(context).state.collect {
                // If reading failed and there is no list yet, use an empty one, so the car gets
                // an answer instead of waiting. MusicLibrary keeps trying.
                val folders = it.folders ?: if (it.failed) emptyList() else return@collect
                if (folders == tree.value) return@collect
                tree.value = folders
                refresh(session)
            }
        }
    }

    /** The music folders, waiting for them to load the first time. */
    private suspend fun loadedTree(session: MediaLibrarySession): List<FolderNode> {
        startLoading(session)
        // Without access to music nothing will ever load, so answer with an empty list.
        if (loading == null) return emptyList()
        return tree.filterNotNull().first()
    }

    private fun rootItem() =
        folderItem(CAR_ROOT, context.getString(R.string.app_name), null, null, LIST_STYLE)

    /** Turns an entry into Media3's format. [headings] puts folders and songs in named sections. */
    private fun describe(
        entry: CarEntry,
        choices: LibraryChoices,
        headings: Boolean = false,
    ): MediaItem = when (entry) {
        CarEntry.FoldersTab -> folderItem(
            id = CAR_FOLDERS,
            title = context.getString(R.string.folders),
            subtitle = null,
            icon = R.drawable.ic_folder,
            layout = TILE_STYLE,
        )
        CarEntry.PlaylistsTab -> folderItem(
            id = CAR_PLAYLISTS,
            title = context.getString(R.string.playlists),
            subtitle = null,
            icon = R.drawable.ic_playlist,
            layout = TILE_STYLE,
        )
        is CarEntry.PlaylistTile -> folderItem(
            id = entry.playlist.key,
            title = entry.playlist.name,
            subtitle = context.resources.getQuantityString(
                R.plurals.song_count, entry.songCount, entry.songCount,
            ),
            icon = PLAYLIST_TILES[entry.tile % PLAYLIST_TILES.size],
            layout = LIST_STYLE,
        )
        CarEntry.NowPlaying -> MediaItem.Builder()
            .setMediaId(CAR_NOW_PLAYING)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(context.getString(R.string.now_playing))
                    .setSubtitle(player.currentMediaItem?.mediaMetadata?.title)
                    .setArtworkUri(iconAddress(R.drawable.car_now_playing))
                    .setIsBrowsable(false)
                    // Android Auto opens the player when something playable is picked.
                    .setIsPlayable(true)
                    .build()
            )
            .build()
        is CarEntry.Folder -> folderItem(
            id = carFolderId(entry.node.path),
            title = context.resources.folderName(entry.node.path, choices.names),
            subtitle = context.resources.getQuantityString(
                R.plurals.song_count, entry.node.songCount, entry.node.songCount,
            ),
            icon = entry.tile?.let { FOLDER_TILES[it % FOLDER_TILES.size] } ?: R.drawable.ic_folder,
            layout = if (headings) LIST_STYLE.withHeading(R.string.folders) else LIST_STYLE,
        )
        is CarEntry.Part -> {
            val numbers = context.getString(R.string.songs_from_to, entry.from, entry.to)
            val names = when {
                entry.first == null || entry.last == null -> null
                entry.first == entry.last -> entry.first
                else -> context.getString(R.string.first_to_last, entry.first, entry.last)
            }
            folderItem(
                id = entry.id,
                title = names ?: numbers,
                subtitle = numbers.takeIf { names != null },
                icon = R.drawable.ic_folder,
                layout = if (headings) LIST_STYLE.withHeading(R.string.songs) else LIST_STYLE,
            )
        }
        is CarEntry.Track -> {
            val item = entry.song.toMediaItem(entry.folder)
            val about = item.mediaMetadata.buildUpon().setIsBrowsable(false).setIsPlayable(true)
            if (headings) {
                about.setExtras(item.mediaMetadata.extras.orEmpty().withHeading(R.string.songs))
            }
            item.buildUpon()
                .setMediaId(carSongId(entry.song, entry.folder))
                .setMediaMetadata(about.build())
                .build()
        }
    }

    private fun Bundle?.orEmpty() = this ?: Bundle.EMPTY

    /** A copy that also names the section this item belongs in. */
    private fun Bundle.withHeading(name: Int) = Bundle(this).apply {
        putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, context.getString(name))
    }

    private fun folderItem(
        id: String,
        title: String,
        subtitle: String?,
        @DrawableRes icon: Int?,
        layout: Bundle,
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(icon?.let(::iconAddress))
                    .setExtras(layout)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()

    /** Android Auto runs separately, so it needs an address where it can find our icon. */
    private fun iconAddress(@DrawableRes icon: Int): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
        .authority(context.packageName)
        .appendPath(context.resources.getResourceTypeName(icon))
        .appendPath(context.resources.getResourceEntryName(icon))
        .build()

    // Playing

    /** The app's screens send only song IDs. This turns each into the address of its file. */
    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> =
        Futures.immediateFuture(mediaItems.mapNotNull(::withFile))

    /**
     * The app's screens send a whole list, which plays as it is. A car sends one song, or spoken
     * words, and we work out the rest of the list.
     */
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaItemsWithStartPosition> {
        val request = mediaItems.singleOrNull()
        val spoken = request?.requestMetadata?.searchQuery
        if (request == null || (spoken == null && !isFromCar(request.mediaId))) {
            return super.onSetMediaItems(
                mediaSession, controller, mediaItems, startIndex, startPositionMs,
            )
        }
        return answer {
            val tree = loadedTree(mediaSession as MediaLibrarySession)
            val choices = loadChoices()
            val picked =
                if (spoken == null) carQueue(request.mediaId, tree, choices)
                else spokenPlaylist(spoken, tree, choices)
            val matches = if (spoken != null) songsMatching(spoken, tree, choices) else emptyList()
            when {
                picked != null -> {
                    val start = player.startOf(picked.songs[picked.index], picked.folder, memory.places)
                    player.shuffleModeEnabled = picked.shuffle
                    val items = picked.songs.mapNotNull { withFile(it.toMediaItem(picked.folder)) }
                    MediaItemsWithStartPosition(items, picked.index, start)
                }
                matches.isNotEmpty() -> {
                    player.shuffleModeEnabled = false
                    val items = matches.mapNotNull { withFile(it.toMediaItem(folder = null)) }
                    MediaItemsWithStartPosition(items, 0, 0)
                }
                // The Now playing tile, "play music", or nothing matched: carry on as we were.
                else -> MediaItemsWithStartPosition(
                    List(player.mediaItemCount, player::getMediaItemAt),
                    player.currentMediaItemIndex,
                    player.currentPosition,
                )
            }
        }
    }

    private fun isFromCar(id: String) = id == CAR_NOW_PLAYING || isCarSongId(id)

    /** Runs [work] without freezing the app, and hands its result to Media3 when it is ready. */
    private fun <T : Any> answer(work: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(work())
            } catch (stopped: CancellationException) {
                result.cancel(false)
                throw stopped
            }
        }
        return result
    }

    private companion object {
        /** Asks the car how to show the [folders] and [songs] inside an item. */
        private fun layout(folders: Int, songs: Int) = Bundle().apply {
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, folders)
            putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, songs)
        }

        /** Large tiles, easy to hit in a car. */
        private val TILE_STYLE = layout(
            folders = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
            songs = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM,
        )

        /** Lines with a small icon, which leave room for long names. */
        private val LIST_STYLE = layout(
            folders = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_LIST_ITEM,
            songs = MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM,
        )
    }
}
