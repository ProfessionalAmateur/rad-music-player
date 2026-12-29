package com.radmusicplayer

/*
 * Finds the music on the phone.
 *
 * Android keeps its own index of media files, called MediaStore. Asking that index is much
 * faster than searching the storage ourselves, and it tells us when files change.
 *
 * Android does not always notice files that other apps save, such as podcast episodes. So we also
 * ask it to check the chosen folders now and then. See keepLookingForFiles().
 */

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How long to wait before trying again after the index could not be read. */
private const val RETRY_MS = 5_000L

/** How long to stay ready after the last listener leaves, such as while the phone rotates. */
private const val KEEP_READY_MS = 5_000L

/** How often to ask Android to check the chosen folders for new files. */
private const val LOOK_EVERY_MS = 2 * 60_000L

/**
 * What is known about the music right now. [folders] is every folder that contains audio, or null
 * while loading for the first time. [failed] is true while the index cannot be read; [folders]
 * then still holds the last list that worked, if any.
 */
data class LibraryState(val folders: List<FolderNode>? = null, val failed: Boolean = false)

/** The address of the whole index of audio files, on the phone itself and on an SD card. */
private val audioUri: Uri
    get() = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

/** The address of one song's file. */
fun songAddress(id: Long): Uri = ContentUris.withAppendedId(audioUri, id)

/** Reads Android's index of the audio files stored on the phone. */
class MusicLibrary private constructor(context: Context) {
    private val app = context.applicationContext
    private val resolver = app.contentResolver

    private var latest = LibraryState()

    /**
     * The music folders. The screens and Android Auto share this, so the work is done once.
     *
     * "stateIn" runs the steps above it only while something is listening, and gives every
     * listener the same result. Listen only after access to music has been allowed.
     */
    val state: StateFlow<LibraryState> = songs()
        .map { songs ->
            latest =
                if (songs == null) latest.copy(failed = true)
                else LibraryState(buildFolderTree(songs))
            latest
        }
        .flowOn(Dispatchers.Default)
        .stateIn(
            CoroutineScope(SupervisorJob() + Dispatchers.Default),
            SharingStarted.WhileSubscribed(KEEP_READY_MS),
            latest,
        )

    /**
     * Emits every audio file now, and again whenever files are added, changed or removed.
     *
     * A Flow is a stream of values over time. The screen redraws itself whenever a new list
     * arrives, which is how new files appear without a refresh button.
     *
     * Emits null if the index could not be read, then keeps trying until it can.
     *
     * Also looks for new files in the meantime. Because the result is shared, that happens once
     * for the screens and the car together, and stops when neither is listening.
     */
    private fun songs(): Flow<List<Song>?> = channelFlow {
        launch { keepLookingForFiles() }
        changes().conflate().collect {
            var songs = loadSongs()
            send(songs)
            while (songs == null) {
                delay(RETRY_MS)
                songs = loadSongs()
                if (songs != null) send(songs)
            }
            // Copying an album triggers many changes at once; reload at most once a second.
            delay(1_000)
        }
    }.flowOn(Dispatchers.IO)

    /** Sends a signal at the start and each time Android reports a change to its index. */
    private fun changes(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        resolver.registerContentObserver(audioUri, true, observer)
        trySend(Unit)
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    /**
     * Asks Android to check the chosen folders for new files now, and again every few minutes
     * until cancelled. Anything it finds goes into its index, which [state] then notices.
     *
     * This costs little: Android only opens files that are new or changed. The choice is read each
     * time, so a folder ticked in the meantime is included.
     */
    private suspend fun keepLookingForFiles() {
        while (true) {
            lookForFiles(app.settingsFile().loadSelected())
            delay(LOOK_EVERY_MS)
        }
    }

    private fun lookForFiles(chosen: Set<String>) {
        // Where each storage volume is, such as "external_primary" at "/storage/emulated/0".
        val volumes = app.getSystemService(StorageManager::class.java).storageVolumes
            .mapNotNull { volume ->
                val name = volume.mediaStoreVolumeName ?: return@mapNotNull null
                volume.directory?.let { name to it.path }
            }
            .toMap()
        val places = chosen.mapNotNull { storagePlace(it, volumes) }
        // Returns right away. Android does the checking in its own process.
        if (places.isNotEmpty()) {
            MediaScannerConnection.scanFile(app, places.toTypedArray(), null, null)
        }
    }

    /** Reads the index, or returns null if that fails. */
    private fun loadSongs(): List<Song>? = try {
        readIndex()
    } catch (problem: RuntimeException) {
        // The index belongs to another part of Android, which can fail in many ways. None of
        // them should close this app. The log can be read in Android Studio.
        Log.w("MusicLibrary", "Could not read the music index", problem)
        null
    }

    /**
     * Reads the index like a table: we name the columns we want, then go row by row.
     * The numbers in getString(4) and so on are positions in the columns list, from zero.
     */
    private fun readIndex(): List<Song>? {
        val columns = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.VOLUME_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        return resolver.query(audioUri, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val fileName = cursor.getString(4) ?: continue
                    val volume = cursor.getString(5) ?: continue
                    val folders = cursor.getString(6).orEmpty().trim('/')
                    add(
                        Song(
                            id = cursor.getLong(0),
                            title = cursor.getString(1) ?: fileName,
                            artist = cursor.getString(2)
                                ?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                            album = cursor.getString(7)
                                ?.takeUnless { it == MediaStore.UNKNOWN_STRING },
                            albumId = cursor.getLong(8),
                            track = cursor.getInt(9),
                            dateAdded = cursor.getLong(10),
                            durationMs = cursor.getLong(3),
                            fileName = fileName,
                            folderPath = if (folders.isEmpty()) volume else "$volume/$folders",
                        )
                    )
                }
            }
        }
    }

    companion object {
        @Volatile
        private var shared: MusicLibrary? = null

        /** The one library used by both the screens and the car. */
        fun get(context: Context): MusicLibrary = shared ?: synchronized(this) {
            shared ?: MusicLibrary(context).also { shared = it }
        }
    }
}
