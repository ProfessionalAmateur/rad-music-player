package com.radmusicplayer

/*
 * What changed in each version, newest first. A button on the About screen shows it.
 *
 * The end of README.md has the same list. ChangeLogTest.kt checks that the two match, and that the
 * version being built has an entry.
 */

class Release(val version: String, val changes: String)

val changeLog = listOf(
    Release(
        "0.7.6",
        "The previous button restarts the song first on the lock screen, headphones and in the car too. " +
            "Fixes for resuming in the car, play next and rotating the phone.",
    ),
    Release(
        "0.7.5",
        "The previous button restarts the song first on the main player too. " +
            "The delete box is smaller and shows the cover art.",
    ),
    Release(
        "0.7.4",
        "Finds new files from other apps, such as podcast episodes, " +
            "when the app opens and every 2 minutes.",
    ),
    Release("0.7.3", "The layout button shows the current layout: folders or one list."),
    Release(
        "0.7.2",
        "The driving screen stays closed after you leave it. " +
            "Settings opens fully on a phone without music.",
    ),
    Release(
        "0.7.1",
        "On the driving screen, the previous button restarts the song first. " +
            "The driving screen also opens for Android Auto.",
    ),
    Release("0.7", "Added this change log."),
    Release(
        "0.6.2",
        "The previous button restarts the first song. A second back press closes the app.",
    ),
    Release("0.6.1", "Lined up the driving screen's playback bar with the play button."),
    Release("0.6", "Added the About screen."),
    Release("0.5.1", "Thicker playback bar and larger buttons on the driving screen."),
    Release(
        "0.5",
        "Added the driving screen, a smoother scroll bar and a mark on partly ticked folders. " +
            "Fixed bugs, and released under the GPLv3 license.",
    ),
    Release("0.4", "New RAD logo."),
    Release("0.3", "The back button asks before closing the app."),
    Release("0.2", "Easier first setup: Choose folders opens right at the folder list."),
    Release(
        "0.1",
        "First version: folder playback, playlists, search, sleep timer, undo and Android Auto.",
    ),
)
