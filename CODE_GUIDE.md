# Code guide

A tour for anyone new to the code. The app is written in Kotlin, and each file starts with a
comment explaining its job.

## Where things are

Source files are in `app/src/main/java/com/radmusicplayer/`. A good reading order:

| File | Job |
| --- | --- |
| `MusicTree.kt` | Describes songs and folders, and arranges and sorts them. Start here: it is plain logic. |
| `MusicLibrary.kt` | Asks Android which music files are on the phone, notices changes, and has it look for new files. The screens and the car share it. |
| `LibrarySettings.kt` | Reads the saved folder choices, for both the phone and the car. |
| `LibraryViewModel.kt` | Holds the data the screens show, and saves the user's choices. |
| `LibraryScreens.kt` | Draws the main screen: the top bar, the tabs and the folder list. |
| `ListRows.kt` | Draws the folder and song lines used in every list, and their menus. |
| `SettingsScreen.kt` | Draws the Settings screen. |
| `AboutScreen.kt` | Draws the About screen, which opens from the bottom of Settings. |
| `ChangeLog.kt` | Lists what changed in each version. Add an entry here and in the README when raising the version. |
| `CommonParts.kt` | Small pieces several screens share, such as the back arrow. |
| `FolderNames.kt` | Lets folders have their own display names. |
| `NameDialog.kt` | Draws the window for typing a name, for folders and playlists. |
| `FolderDrag.kt` | Lets the main folders be dragged into a new order. |
| `PinnedFolder.kt` | Keeps the current folder at the top while scrolling. |
| `ScrollBar.kt` | Draws long lists with a scroll bar that hides when not in use. |
| `PlaybackService.kt` | Plays the music, even when the app is not on screen. |
| `Playlists.kt` | What a playlist is, and the rules for changing one. Plain logic. |
| `PlaylistStore.kt` | Saves playlists, and turns them into text for export and import. |
| `PlaylistViewModel.kt` | Carries out playlist changes, export and import. |
| `PlaylistScreens.kt` | Draws the Playlists tab. |
| `PlaylistDialogs.kt` | Asks for playlist names and which playlist to add a song to. |
| `SongPicker.kt` | Draws the screen for adding many songs at once. |
| `SearchScreen.kt` | Draws the search screen. |
| `CarLibrary.kt` | Decides what Android Auto lists and plays, and searches for songs. Plain logic. |
| `MusicBrowser.kt` | Answers Android Auto and other outside requests, and limits who may ask. |
| `CarConnection.kt` | Notices when Android Auto connects, to resume music and open the driving screen. |
| `FolderPlaces.kt` | Decides whether a song resumes or starts from the beginning. |
| `PlaybackMemory.kt` | Saves the last list played and your place in each folder. |
| `SafeFile.kt` | Saves a file without ever leaving a damaged one behind. |
| `CoverArt.kt` | Gets a song's cover art and draws it. |
| `DeleteSong.kt` | Asks for confirmation, then has Android delete a song file. |
| `AutoPlay.kt` | Starts music when the app opens or Bluetooth connects. |
| `AutoPlaySection.kt` | Draws the settings for playing automatically. |
| `SleepTimer.kt` | Fades out and stops the music after a time or number of songs. |
| `SleepTimerDialog.kt` | Draws the moon button and the window for setting the timer. |
| `SkipTimes.kt` | The adjustable skip lengths. |
| `PlayerViewModel.kt` | Passes requests such as "pause" to the service, and reports what is playing. |
| `PlayerPanel.kt` | Draws the song name, seek bar and playback buttons. |
| `DrivingScreen.kt` | Draws the large buttons shown while driving, and notices when Bluetooth is connected. |
| `DrivingMode.kt` | Decides when the driving screen opens and closes by itself. |
| `Theme.kt` | Sets the colors, with a few numbers that are easy to adjust. |
| `MainActivity.kt` | Starts the app, asks for music access, and picks the screen. |

Other useful places:

- `app/src/main/AndroidManifest.xml`: tells Android about the app, including its permissions.
- `app/src/main/res/values/strings.xml`: all the text shown on screen.
- `app/src/main/res/drawable/`: the icons.
- `app/src/test/`: automated tests, which also show how the logic should behave.
- `app/build.gradle.kts` and `gradle/libs.versions.toml`: build settings and library versions.

## How it fits together

```
Android's media index -> MusicLibrary -> LibraryViewModel -> screens
                                               ^                |
                                               +---- taps ------+
```

Data flows to the screens, and taps flow back to the view model. The view model updates its data
and the screens redraw themselves.

Playback works the same way, with the service in place of the media index:

```
PlaybackService <-> PlayerViewModel <-> PlayerPanel
       ^
       +---- lock screen, headphones, Bluetooth, Android Auto
```

## Example: changing the sort order

1. `SortButton` in `LibraryScreens.kt` shows the menu and reports the choice.
2. `setSort` in `LibraryViewModel.kt` saves it.
3. The main screen redraws and calls `visibleRows` in `MusicTree.kt`.
4. `allSongs` in the same file puts the songs in the new order.

## Try a safe change

Edit some text in `strings.xml`, then press Run in Android Studio to see it on your phone.

## Two versions of the app

- **Debug** is for testing. It is what Run in Android Studio installs. It is larger and slower, and
  a computer approved for USB debugging can read the app's private data.
- **Release** is for everyday use: small, fast, and closed to debugging tools.

Android only accepts an update signed with the same key as the installed app. Run
`scripts/create-signing-key.sh` once to make that key. It is kept in `~/.rad-music-player`, outside
this project, and is never uploaded. Back that folder up: without it, the app can only be replaced by
uninstalling it, which erases its playlists and settings.

To build the release version, run `./gradlew assembleRelease`. The result is
`app/build/outputs/apk/release/app-release.apk`.
