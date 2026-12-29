# Rad Music Player plan

A private, offline music player. Supports Android 14 and newer.

## Features

### Music library
- Play music files stored on the phone. No streaming.
- Settings: choose which folders to scan. A folder with only some folders inside it chosen shows a dim box with a down arrow.
- Refresh automatically when files are added or removed. Android misses some files that other apps
  save, so ask it to check the chosen folders when the app opens and every 2 minutes after. While
  the app is hidden this waits until it is opened again, to save battery, unless a car is connected.
- Folder tree of music files, with the current song highlighted.
- Show each chosen folder as a folder tree or as one straight list of all its songs.
- Sort each straight list by folder, album, artist, title, or date added.
- Draggable scroll bar when a list does not fit on screen. It starts below the pinned folder and
  fades away when not in use.
- Long press a song to delete it permanently from the phone, after confirming. The app shows the cover
  art (or a music note) and title first, then Android asks too.
- Long press a folder to give it a display name, used in the app and in Android Auto. The real
  folder is not renamed.
- Long press a main folder and drag it to change the order, which Android Auto uses too. Subfolders
  stay in alphabetical order.
- Keep the current folder pinned to the top while scrolling; tap it to close it.
- The phone's back button closes one folder at a time, starting with the one the current song is
  in, until all are closed.
  This can be turned off in Settings.
- At the top level, back asks before closing the app, and back once more closes it. Closing stops
  the music and saves the place.
- Search the chosen folders by title, artist, album or folder, with matching titles first.

### Playback
- Play, pause, next song, previous song. Previous restarts a song that is more
  than 3 seconds in, or the first song. Pressed again, it goes to the song before.
- Skip forward and back by a long and a short amount (default 1 minute and 10 seconds). Amounts are set in Settings.
  One button each way: one tap for the short skip, two quick taps for the long one.
- Seek bar.
- Undo button for 10 seconds after changing songs, returning to the same song and position.
  Several changes can be undone one at a time.
- Shuffle or linear playback set per folder. Subfolders follow their parent unless changed.
- Repeat: off, one song, or the whole folder/playlist.
- Play next: long press a song to play it after the current one, also while shuffled.
- Reopen the app where playback left off.
- When the app opens, open the folders above the current song and scroll to it.
- Double tap the song name in the player to jump to it in the list.
- Show the current song's folder path in the title bar, starting from the chosen folder. The app's
  name appears there when nothing has been played.
- Outline the current song, or the closed folder containing it, in orange.
- Each folder remembers its last song and position. Coming back after playing something in
  another folder, that song resumes. Changing songs within a folder starts them from the beginning.
- Background playback, with lock screen, notification and headphone controls, including
  previous and next song and the short skips.
- Pause for calls and when headphones disconnect.

### Auto-resume
- Resume when the app is opened.
- Resume when a chosen Bluetooth device connects. Devices are picked in Settings, so a watch, for example, does not start music.
- Resume once per drive when Android Auto connects, unless something is already playing.
- Each can be turned on or off.

### Driving screen
- Opens by itself while Android Auto or any Bluetooth audio device is connected, and returns to the
  main screen when it disconnects. Android does not let the app come to the front by itself.
- The same top bar as the main screen, then the song's cover art (or a music note), name, artist
  and album, and the playback bar.
- Keeps the phone's screen on.
- Three rows of large buttons: play/pause; previous and next song; long and short skips each way.
- Previous restarts a song that is more than 3 seconds in. Pressed again, it goes to the song before.
  The lock screen, headphones and the car follow the same rule.
- Slide left on the main screen to open it at any time, and right to go back.
  Both screens follow the finger.
- The back button or sliding right leaves it until the next connection.

### Playlists
- Create playlists from individual songs in any chosen folder, and play them.
- Add songs from a long press, or tick many at once in the folder tree.
- Rename and delete playlists, and reorder and remove their songs. Song files are not touched.
- Each playlist has its own shuffle setting, and remembers its place as folders do.
- Songs that are missing or outside the chosen folders are kept but not shown.
- Export and import all playlists as one file. Importing never overwrites a playlist.

### Sleep timer
- Set by hours, minutes or number of songs.
- Timed mode fades out over the last 30 seconds; song mode stops after the last song.
- Song mode counts the current song and any that play to the end, but not skipped ones.
- A moon button on the main screen shows what is left. The last choice is offered again.

### Android Auto
- Browse the chosen folders with the same order, straight lists and shuffle settings as the phone.
- A Playlists tab, once there is a playlist, and search.
- A large Now playing tile comes first in the Folders tab, because Android Auto's own button for
  returning to the player cannot be moved or enlarged.
- Chosen folders are large, color-coded tiles under one Folders tab. Inside, folders and songs
  are in separate sections.
- Previous, play/pause and next, plus the four skip buttons.
- Spoken requests by playlist, title, artist, album or folder name.
- Only Android Auto and trusted parts of Android can see the music list, not other apps.
- Lists of more than 300 songs are split into parts, because Android Auto cuts off longer ones.
  Playback and shuffle still cover the whole list.
- Google controls the layout, so not every skip button may be visible at once.

### Privacy
- No data collection, ads, analytics or accounts.
- No internet permission, so Android blocks the app from going online.
- Android cloud backup is turned off. Moving straight to a new phone during its setup is allowed.

## Build order

1. Basic app that runs on the phone
2. Folder selection, tree view and automatic refresh
3. Playback, buttons, and lock screen controls
4. Skip-time settings, per-folder shuffle, repeat and resume
5. Playlists, search, play next and export
6. Sleep timer
7. Bluetooth auto-resume
8. Android Auto, including auto-resume

Each stage is tested on the phone before the next begins.
