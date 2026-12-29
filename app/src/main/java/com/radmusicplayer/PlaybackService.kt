package com.radmusicplayer

/*
 * Plays the music.
 *
 * A Service keeps running when the app is not on screen, which is what lets music continue
 * with the phone locked. The screens do not touch the player directly: they send requests
 * through a "media session". The lock screen, headphones, Bluetooth and Android Auto use the same
 * session. MusicBrowser.kt answers their requests.
 */

import android.Manifest
import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Stop trying after this many files in a row fail, in case none of them can be played. */
private const val MAX_FAILURES = 5

/** How often to save the position during a song. Pausing and changing songs save it exactly. */
private const val SAVE_EVERY_MS = 15_000L

// Media3 marks some features as "unstable", meaning their names may change in later versions.
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private lateinit var memory: PlaybackMemory
    private lateinit var settings: SharedPreferences
    private var session: MediaLibrarySession? = null
    private lateinit var browser: MusicBrowser
    private lateinit var car: CarConnection
    private lateinit var sleepTimer: SleepTimer

    /** Runs background jobs that should end when the service does. */
    private val scope = MainScope()

    // Saves must finish even if the service is closing, and one at a time so the newest wins.
    private val saving = CoroutineScope(Dispatchers.IO.limitedParallelism(1))

    // Android only holds this listener loosely, so we must keep our own reference to it.
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        session?.let {
            if (changesSkipButtons(key)) it.setMediaButtonPreferences(skipButtons())
            if (changesCarLists(key)) browser.refresh(it)
        }
    }

    override fun onCreate() {
        super.onCreate()
        memory = PlaybackMemory(this)
        settings = settingsFile()
        val music = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this)
            // "true" pauses for phone calls and when another app starts playing.
            .setAudioAttributes(music, true)
            // Pauses when headphones are unplugged or disconnect.
            .setHandleAudioBecomingNoisy(true)
            // Stops the phone from sleeping in the middle of a song.
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // "Previous" on the lock screen, headphones and in the car restarts a song that is
            // further along than this, the same as the app's own buttons.
            .setMaxSeekToPreviousPositionMs(RESTART_AFTER_MS)
            .build()
        player.repeatMode = memory.repeatMode
        player.shuffleModeEnabled = memory.shuffle
        player.addListener(SkipBrokenFiles())
        val restoring = scope.launch { restoreLastTime() }

        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        car = CarConnection(this, scope, player)
        val playlists = PlaylistStore.get(this).playlists
        browser = MusicBrowser(
            this, scope, player, memory, settings, playlists, restoring,
            onCarConnected = {
                scope.launch {
                    restoring.join()
                    car.resume()
                }
            },
            playNext = ::playNext,
            // The position is saved as the music pauses. While a car is connected, the service stays.
            close = ::pauseAllPlayersAndStopSelf,
        )
        session = MediaLibrarySession.Builder(this, PlayerWithOurSkips(), browser)
            .setSessionActivity(openApp)
            .setMediaButtonPreferences(skipButtons())
            .build()
        player.addListener(SaveWhilePlaying())
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                session?.let(browser::songChanged)
            }
        })
        settings.registerOnSharedPreferenceChangeListener(settingsChanged)
        car.start()
        sleepTimer = SleepTimer(player, scope)
        sleepTimer.start()
        // Keep the car up to date. The first value is the current list, which is not a change.
        scope.launch { playlists.drop(1).collect { session?.let(browser::refresh) } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    override fun onDestroy() {
        savePosition()
        settings.unregisterOnSharedPreferenceChangeListener(settingsChanged)
        car.stop()
        sleepTimer.stop()
        scope.cancel()
        session?.release()
        session = null
        player.release()
        super.onDestroy()
    }

    /**
     * Loads the list from last time, ready but silent until the user presses play. Reading the
     * file happens in the background, so that the app opens without waiting for it.
     */
    private suspend fun restoreLastTime() {
        val saved = withContext(Dispatchers.IO) { memory.loadQueue() }
        val remember = RememberPlayback()
        // In that moment a song may have been picked in the car. If so, keep that one.
        val wasPicked = player.mediaItemCount > 0
        if (!wasPicked && saved != null) {
            player.setMediaItems(saved.items.mapNotNull(::withFile), saved.index, saved.positionMs)
        }
        shuffleFromCurrent()
        // Added only now, so that restoring the list does not save it all over again.
        player.addListener(remember)
        player.addListener(ShuffleFromCurrentSong())
        if (wasPicked) {
            remember.onTimelineChanged(
                player.currentTimeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED,
            )
        }
    }

    private fun savePosition() {
        val item = player.currentMediaItem ?: return
        val position = player.currentPosition
        savePlace(item, position)
        memory.saveSpot(player.currentMediaItemIndex, position)
    }

    private fun savePlace(item: MediaItem, positionMs: Long) {
        val folder = item.folder ?: return
        memory.places.save(folder, item.mediaId, positionMs, item.mediaMetadata.durationMs ?: 0)
    }

    /**
     * Makes a new random order that begins with the current song.
     * Otherwise it could land near the end of the order, and playback would stop early.
     */
    private fun shuffleFromCurrent() {
        val count = player.mediaItemCount
        if (count == 0) return
        val current = player.currentMediaItemIndex
        val order = listOf(current) + ((0 until count) - current).shuffled()
        player.setShuffleOrder(DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
    }

    /** Puts a song right after the current one. If nothing is loaded or the list is over, plays it now. */
    private fun playNext(item: MediaItem) {
        val song = withFile(item) ?: return
        if (player.mediaItemCount == 0) {
            player.setMediaItem(song)
            player.prepare()
            player.play()
            return
        }
        val isOver = player.playbackState == Player.STATE_ENDED
        val current = player.currentMediaItemIndex
        val order = shuffledOrder()
        player.addMediaItem(current + 1, song)
        val newOrder = orderAfterInsert(order, current).toIntArray()
        player.setShuffleOrder(DefaultShuffleOrder(newOrder, Random.nextLong()))
        if (isOver) {
            player.seekTo(current + 1, 0)
            player.play()
        }
    }

    /** The order songs play in while shuffle is on, as positions in the list. */
    private fun shuffledOrder(): List<Int> {
        val list = player.currentTimeline
        fun Int.ifFound() = takeIf { it != C.INDEX_UNSET }
        return generateSequence(list.getFirstWindowIndex(true).ifFound()) {
            list.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true).ifFound()
        }.toList()
    }

    /**
     * The extra buttons in the notification, on the lock screen and in the car. When there is
     * not room for all of them, the first ones are shown.
     */
    private fun skipButtons(): List<CommandButton> {
        val times = settings.loadSkipTimes()
        val short = resources.skipName(times.short)
        val long = resources.skipName(times.long)
        // Icons with a number exist only for some amounts, so others use a plain arrow.
        val (backIcon, forwardIcon) = when (times.short) {
            5 -> CommandButton.ICON_SKIP_BACK_5 to CommandButton.ICON_SKIP_FORWARD_5
            10 -> CommandButton.ICON_SKIP_BACK_10 to CommandButton.ICON_SKIP_FORWARD_10
            15 -> CommandButton.ICON_SKIP_BACK_15 to CommandButton.ICON_SKIP_FORWARD_15
            30 -> CommandButton.ICON_SKIP_BACK_30 to CommandButton.ICON_SKIP_FORWARD_30
            else -> CommandButton.ICON_SKIP_BACK to CommandButton.ICON_SKIP_FORWARD
        }
        // "Overflow" means the extra places, which leaves room for previous and next song.
        fun button(icon: Int, name: String) = CommandButton.Builder(icon)
            .setDisplayName(name)
            .setSlots(CommandButton.SLOT_OVERFLOW)
        return listOf(
            button(backIcon, getString(R.string.skip_back, short))
                .setPlayerCommand(Player.COMMAND_SEEK_BACK).build(),
            button(forwardIcon, getString(R.string.skip_forward, short))
                .setPlayerCommand(Player.COMMAND_SEEK_FORWARD).build(),
            button(CommandButton.ICON_REWIND, getString(R.string.skip_back, long))
                .setSessionCommand(LONG_SKIP_BACK).build(),
            button(CommandButton.ICON_FAST_FORWARD, getString(R.string.skip_forward, long))
                .setSessionCommand(LONG_SKIP_FORWARD).build(),
        )
    }

    /** The normal player, except that skips use the length chosen in Settings. */
    private inner class PlayerWithOurSkips : ForwardingPlayer(player) {
        override fun getSeekBackIncrement() = settings.loadSkipTimes().short * 1_000L
        override fun getSeekForwardIncrement() = settings.loadSkipTimes().short * 1_000L
        override fun seekBack() = skipBy(-seekBackIncrement)
        override fun seekForward() = skipBy(seekForwardIncrement)

        // Normally skipping is not offered until a song's file has been opened. Ours works
        // before that too, using the length from the song's tags.
        override fun getAvailableCommands(): Player.Commands {
            val normal = super.getAvailableCommands()
            if (knownDuration() <= 0) return normal
            return normal.buildUpon()
                .addAll(Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD)
                .build()
        }

        override fun isCommandAvailable(command: Int) = availableCommands.contains(command)
    }

    /**
     * While music plays, saves the position regularly in case the phone shuts the app down.
     * Nothing runs while it is paused, because RememberPlayback saves the position at that moment.
     */
    private inner class SaveWhilePlaying : Player.Listener {
        private var timer: Job? = null

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            timer?.cancel()
            if (!isPlaying) return
            timer = scope.launch {
                while (true) {
                    delay(SAVE_EVERY_MS)
                    savePosition()
                }
            }
        }
    }

    /** Saves the list, the position and the playback modes as they change. */
    private inner class RememberPlayback : Player.Listener {
        private var savedList: Any? = null

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // This also fires for small updates, so check that the list really changed. The
            // count catches a song being removed.
            val list = timeline.identity() to timeline.windowCount
            if (list == savedList) return
            savedList = list
            val items = List(player.mediaItemCount, player::getMediaItemAt)
            saving.launch { memory.saveQueue(items) }
            savePosition()
        }

        /**
         * Called when playback jumps, including to another song. When we leave for a different
         * folder, this saves the exact place in the old one. Within the same folder there is
         * nothing to keep, because the new song takes over as that folder's last song.
         */
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            val old = oldPosition.mediaItem
            if (old != null && old.folder != newPosition.mediaItem?.folder) {
                savePlace(old, oldPosition.positionMs)
            }
            savePosition()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) savePosition()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            memory.repeatMode = repeatMode
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            memory.shuffle = shuffleModeEnabled
        }
    }

    private inner class ShuffleFromCurrentSong : Player.Listener {
        private var shuffledList: Any? = null

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Shuffling is itself a timeline change; without this check it would repeat forever.
            val list = timeline.identity()
            if (list == shuffledList) return
            shuffledList = list
            shuffleFromCurrent()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) shuffleFromCurrent()
        }
    }

    /** Media3 gives every list we load new internal IDs, so the first one identifies the list. */
    private fun Timeline.identity(): Any? =
        if (isEmpty) null else getWindow(0, Timeline.Window()).uid

    /** If a file is damaged or was deleted, says so and moves on instead of stopping. */
    private inner class SkipBrokenFiles : Player.Listener {
        private var failures = 0

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) failures = 0
        }

        override fun onPlayerError(error: PlaybackException) {
            val title = player.mediaMetadata.title ?: getString(R.string.this_song)
            Toast.makeText(
                this@PlaybackService,
                getString(R.string.cannot_play, title),
                Toast.LENGTH_SHORT,
            ).show()
            failures++
            val allowed = isAllowed(Manifest.permission.READ_MEDIA_AUDIO)
            if (allowed && failures < MAX_FAILURES && player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
            }
        }
    }
}

/** Adds the address of the song's file, which the player needs. */
fun withFile(item: MediaItem): MediaItem? {
    val id = item.mediaId.toLongOrNull() ?: return null
    return item.buildUpon().setUri(songAddress(id)).build()
}
