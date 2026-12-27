package com.radmusicplayer

/*
 * Connects the screens to PlaybackService.
 *
 * It sends requests such as "pause" to the service, and keeps a simple description of what is
 * playing (PlayerState) for the screens to show.
 */

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import java.util.concurrent.ExecutionException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerState(
    val songId: Long,
    val title: String,
    val artist: String?,
    val album: String?,
    /** Also true while a phone call holds the music up. See isMeantToPlay. */
    val isPlaying: Boolean,
    val durationMs: Long,
    val hasNext: Boolean,
    /** The folder this list came from. */
    val folder: String?,
    /** One of the Player.REPEAT_MODE values. */
    val repeatMode: Int,
)

/** How long the undo button stays after changing songs. */
private const val UNDO_SECONDS = 10

/** Going back to the start sooner than this into a song is not worth an undo step. */
private const val MIN_UNDO_RESTART_MS = 1_000

/** On the driving screen, "previous" restarts a song that is further along than this. */
private const val RESTART_AFTER_MS = 3_000

/** Whether "previous" starts the current song over, instead of going to the one before it. */
fun previousRestarts(positionMs: Long, hasPrevious: Boolean, restartFirst: Boolean): Boolean =
    !hasPrevious || restartFirst && positionMs > RESTART_AFTER_MS

/** The most song changes that can be undone, so the list cannot grow without limit. */
private const val MAX_UNDO_STEPS = 50

/** What the undo button shows: song changes that can be undone, and time left to do it. */
data class UndoState(val steps: Int, val secondsLeft: Int)

/** Everything needed to go back to how things were before one song change. */
private class UndoPoint(
    val items: List<MediaItem>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val wasPlaying: Boolean,
)

/** Where a skip lands, never before the start or past the end of the song. */
fun skipTarget(positionMs: Long, changeMs: Long, durationMs: Long): Long =
    (positionMs + changeMs).coerceIn(0, durationMs.coerceAtLeast(0))

/**
 * Whether music is playing, or will carry on by itself, for example after a phone call. The
 * button must offer "pause" then, or there would be no way to stop it from starting again.
 */
fun isMeantToPlay(playWhenReady: Boolean, playbackState: Int): Boolean = playWhenReady &&
    (playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

private fun Player.isMeantToPlay() = isMeantToPlay(playWhenReady, playbackState)

@OptIn(UnstableApi::class)
class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow<PlayerState?>(null)

    /** What is playing, or null when nothing has been chosen. */
    val state: StateFlow<PlayerState?> = _state.asStateFlow()

    /**
     * True when the list should scroll to the current song: when the app opens, and after a
     * double tap on the song name.
     */
    var shouldShowCurrentSong = true

    // A stack: the newest change is added at the end, and undo takes from the end.
    private val undoPoints = ArrayDeque<UndoPoint>()
    private var undoTimer: Job? = null
    private val _undoState = MutableStateFlow<UndoState?>(null)

    /** Null when there is nothing to undo. */
    val undoState: StateFlow<UndoState?> = _undoState.asStateFlow()

    private val _jumps = MutableStateFlow(0)

    /** Goes up by one whenever the position jumps, such as after a skip or a change of song. */
    val jumps: StateFlow<Int> = _jumps.asStateFlow()

    private val memory = PlaybackMemory(app)
    private var player: MediaController? = null

    /** A song tapped before the player was ready. It starts as soon as it can. */
    private var playWhenConnected: (() -> Unit)? = null

    // Connecting takes a moment, so we get a "future": a promise of a controller to come.
    private val connecting = MediaController.Builder(
        app,
        SessionToken(app, ComponentName(app, PlaybackService::class.java)),
    ).buildAsync()

    init {
        connecting.addListener({
            player = try {
                // Closing the app before the connection is ready cancels it.
                if (connecting.isCancelled) null else connecting.get()
            } catch (_: ExecutionException) {
                null
            }
            player?.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (events.contains(Player.EVENT_POSITION_DISCONTINUITY)) _jumps.value++
                    updateState()
                }
            })
            updateState()
            val tapped = playWhenConnected
            playWhenConnected = null
            if (tapped != null) {
                if (player != null) tapped()
                return@addListener
            }
            // This runs once each time the app is opened, not when the phone is rotated.
            if (app.settingsFile().loadAutoPlay().onOpen &&
                app.isAllowed(Manifest.permission.READ_MEDIA_AUDIO)
            ) {
                player?.resumeIfPaused()
            }
        }, app.mainExecutor)
    }

    private fun updateState() {
        val player = player ?: return
        val item = player.currentMediaItem
        _state.value = item?.let {
            PlayerState(
                songId = it.mediaId.toLongOrNull() ?: -1,
                title = it.mediaMetadata.title?.toString().orEmpty(),
                artist = it.mediaMetadata.artist?.toString(),
                album = it.mediaMetadata.albumTitle?.toString(),
                isPlaying = player.isMeantToPlay(),
                durationMs = player.knownDuration(),
                hasNext = player.hasNextMediaItem(),
                folder = it.folder,
                repeatMode = player.repeatMode,
            )
        }
    }

    /** Changes constantly, so the screen asks for it instead of being told. */
    fun positionMs(): Long = player?.currentPosition ?: 0

    /**
     * Plays [song], then the rest of [queue]. If it was the last song played in [folder], it
     * continues where it was left. FolderPlaces.kt explains the rules.
     *
     * [folder] is where the list came from: a folder, a playlist's key, or null for search
     * results. [shuffle] is its setting.
     */
    fun play(song: Song, queue: List<Song>, folder: String?, shuffle: Boolean) {
        val player = player
        if (player == null) {
            // Still connecting. Another tap replaces this one, so the last song tapped wins.
            if (!connecting.isDone) playWhenConnected = { play(song, queue, folder, shuffle) }
            return
        }
        // The user picked this song from the list, so there is no need to scroll to it.
        shouldShowCurrentSong = false
        val id = song.id.toString()
        if (player.currentMediaItem?.mediaId != id) prepareUndo()
        val position = player.startOf(song, folder, memory.places)
        player.shuffleModeEnabled = shuffle
        player.setMediaItems(
            queue.map { it.toMediaItem(folder) },
            queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
            position,
        )
        player.prepare()
        player.play()
    }

    /**
     * Plays [song] when the current one ends, then carries on with the list. The service does the
     * work, because only it can place the song correctly while shuffle is on.
     */
    fun playNext(song: Song) {
        val player = player ?: return
        // Counts as part of the current list, so that list keeps its shuffle setting.
        val item = song.toMediaItem(player.currentMediaItem?.folder)
        player.sendCustomCommand(PLAY_NEXT, item.toBundle(MediaLibraryInfo.INTERFACE_VERSION))
    }

    /** Takes a deleted song out of the current list. If it was playing, the next one starts. */
    fun removeSong(songId: Long) {
        val player = player ?: return
        // The noted lists may contain the deleted song, so they can no longer be brought back.
        clearUndo()
        val id = songId.toString()
        // Counting down, because removing a song shifts the ones after it.
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (player.getMediaItemAt(i).mediaId == id) player.removeMediaItem(i)
        }
    }

    fun setShuffle(on: Boolean) {
        player?.shuffleModeEnabled = on
    }

    /** Steps through: repeat off, repeat the whole list, repeat one song. */
    fun changeRepeat() {
        val player = player ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playOrPause() {
        val player = player ?: return
        if (player.isMeantToPlay()) {
            player.pause()
            return
        }
        when (player.playbackState) {
            // After an error the player needs preparing again.
            Player.STATE_IDLE -> player.prepare()
            // At the end of the list, play the last song again.
            Player.STATE_ENDED -> player.seekToDefaultPosition()
        }
        player.play()
    }

    /**
     * Stops the music when the user closes the app. The service has to do this itself, or its
     * notification would stay behind.
     */
    fun stopMusic() {
        player?.sendCustomCommand(CLOSE, Bundle.EMPTY)
    }

    /** Moves within the song. Use a negative number to go back. */
    fun skipBy(changeMs: Long) {
        val player = player ?: return
        val duration = player.knownDuration()
        if (duration > 0) seekTo(skipTarget(player.currentPosition, changeMs, duration))
    }

    /**
     * Moves to a position in the current song. This names the song as well, because until a song's
     * file has been opened, the player ignores requests that give only a position.
     */
    fun seekTo(positionMs: Long) {
        val player = player ?: return
        player.seekTo(player.currentMediaItemIndex, positionMs)
    }

    /**
     * Notes the current song and position, just before moving to another song. Each change adds
     * its own note, so five quick skips can be undone one at a time.
     */
    private fun prepareUndo() {
        val player = player ?: return
        if (player.mediaItemCount == 0) return
        if (undoPoints.size == MAX_UNDO_STEPS) undoPoints.removeFirst()
        undoPoints.addLast(
            UndoPoint(
                items = List(player.mediaItemCount, player::getMediaItemAt),
                index = player.currentMediaItemIndex,
                positionMs = player.currentPosition,
                shuffle = player.shuffleModeEnabled,
                wasPlaying = player.isMeantToPlay(),
            )
        )
        startUndoCountdown()
    }

    /** Starts from the full time again after every song change and every undo. */
    private fun startUndoCountdown() {
        undoTimer?.cancel()
        undoTimer = viewModelScope.launch {
            for (seconds in UNDO_SECONDS downTo 1) {
                _undoState.value = UndoState(undoPoints.size, seconds)
                delay(1_000)
            }
            clearUndo()
        }
    }

    private fun clearUndo() {
        undoTimer?.cancel()
        undoPoints.clear()
        _undoState.value = null
    }

    /** Goes back one song change, to the same song and position. */
    fun undo() {
        val player = player ?: return
        val before = undoPoints.removeLastOrNull() ?: return
        if (undoPoints.isEmpty()) clearUndo() else startUndoCountdown()
        val currentIds = List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
        if (currentIds == before.items.map { it.mediaId }) {
            player.seekTo(before.index, before.positionMs)
        } else {
            // A song was picked from a different list, so bring the old list back too.
            player.shuffleModeEnabled = before.shuffle
            player.setMediaItems(before.items, before.index, before.positionMs)
        }
        if (before.wasPlaying) {
            player.prepare()
            player.play()
        } else {
            player.pause()
        }
    }

    fun next() {
        val player = player ?: return
        // Without this check, undo would offer to go back from a change that never happened.
        if (!player.hasNextMediaItem()) return
        prepareUndo()
        player.seekToNextMediaItem()
    }

    /**
     * Goes to the previous song. If this is the first one, starts it from the beginning.
     *
     * With [restartFirst], any song that is a few seconds in starts from the beginning. The song is
     * then at its start, so pressing again goes to the previous one.
     */
    fun previous(restartFirst: Boolean = false) {
        val player = player ?: return
        if (previousRestarts(player.currentPosition, player.hasPreviousMediaItem(), restartFirst)) {
            if (player.currentPosition >= MIN_UNDO_RESTART_MS) prepareUndo()
            seekTo(0)
            return
        }
        prepareUndo()
        player.seekToPreviousMediaItem()
    }

    /** Disconnects this screen. Music keeps playing, because the service owns the player. */
    override fun onCleared() {
        MediaController.releaseFuture(connecting)
    }
}
