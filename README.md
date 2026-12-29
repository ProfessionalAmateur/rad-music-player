# Rad Music Player

A private, offline music player for Android. It plays the music files on your phone and never
connects to the internet. No ads, accounts or tracking.

- **Your folders:** pick the folders to play. New songs appear automatically.
- **Your place:** each folder and playlist continues where you left off.
- **Your controls:** adjustable skips, shuffle per folder, undo, playlists, search and a sleep timer.
- **Your car:** Android Auto, plus a driving screen with large buttons.

**Quick start:** [download](#download) and install the app, tap **Allow access**, tap **Choose
folders** and tick your music folders. Go back, open a folder and tap a song.

<p align="center">
  <img src="docs/screenshots/slideshow.gif" alt="Slideshow of the app: main screen, choosing folders, playlists, search, sleep timer and driving screen" width="720">
</p>

## Download

**[Download rad-music-player.apk](https://github.com/ProfessionalAmateur/rad-music-player/releases/latest/download/rad-music-player.apk)**
(about 4 MB) or see [all versions](https://github.com/ProfessionalAmateur/rad-music-player/releases).

- Requires Android 14 or newer.

## Instructions

### Install

This app is not in the Play Store, so you install it from a file (also called sideloading). Android will
ask you to allow this the first time.

1. On your phone, download the file above and open it.
2. If Android blocks the install, tap **Settings**, allow your browser to install apps, and go back.
3. Tap **Install**.

**Update:** install the new version over the old one. Do not uninstall first, because that erases your
playlists and settings.

### Choose folders

1. Open the app and tap **Allow access**, then allow it in Android's message.
2. Tap **Choose folders**.
3. Tick each folder to use. Tap a folder's name to see the folders inside it.
4. Tap the back arrow.

| Box | Meaning |
| --- | --- |
| Tick | This folder and everything inside it is used |
| Down arrow | Only something inside it is ticked |
| Empty | Not used |

To change folders later, open **Settings** (the sliders icon) and scroll to **Music folders**.

### Play music

Tap a folder, then a song. The rest of the folder plays after it.

| To | Do this |
| --- | --- |
| Skip 10 seconds | Tap a double arrow once |
| Skip 1 minute | Tap a double arrow twice |
| Next song | Tap the right arrow with a line beside it |
| Restart the song | Tap the left arrow with a line beside it |
| Previous song | Tap that arrow twice |
| Move within a song | Drag the orange marker |
| Undo a song change | Tap the orange arrow within 10 seconds |
| Repeat the list or one song | Tap the repeat button |
| Find the current song in the list | Double tap its name in the player |
| Play a song next | Long press it and choose **Play next** |
| Delete a song from the phone | Long press it and choose **Delete from phone…**. Tap **Delete permanently**, then **Allow**. This is permanent. |

### Organize folders

| To | Do this |
| --- | --- |
| Shuffle | Tap the crossed arrows beside the folder. Bright means on. |
| Show all songs without subfolders | Tap the folder button on the right of a main folder. It becomes a list button; tap that to go back. |
| Sort that list | Tap the sort button beside it |
| Rename a folder in the app | Long press it and choose **Change display name…** |
| Reorder main folders | Long press one, then drag |
| Close folders one at a time | Use the phone's back button |
| Close the app | With all folders closed, press back twice |

### Playlists

| To | Do this |
| --- | --- |
| Create one | On the **Playlists** tab, tap **New playlist** |
| Add songs | Open the playlist, tap **+**, tick songs or folders, then tap **Add** |
| Move or remove a song | Long press it in the playlist |
| Rename or delete a playlist | Long press it on the **Playlists** tab |
| Back up or restore | Open the **⋮** menu and choose **Export** or **Import** |

### Search

Tap the magnifying glass and type a song, artist, album or folder name.

### Sleep timer

Tap the moon, choose **Time** or **Songs**, then tap **Start**. Tap the moon again to change it or turn
it off.

### Driving screen

<img src="docs/screenshots/driving-screen.png" alt="The driving screen: cover art, playback bar and large buttons" width="240">

- **Open:** slide left on the main screen. With a song loaded, it also opens in the app while Android
  Auto or Bluetooth audio is connected, including headphones and speakers.
- **Close:** slide right or press back. It also closes when they disconnect.
- **Previous song:** press once to restart the current song, and again to go to the one before it.
- The phone's screen stays on while it is open.

### Android Auto

Set this up once, while parked. Menu names vary slightly between phones.

1. In the phone's settings, search for **Android Auto** and open it.
2. Tap **Version** repeatedly until it offers developer settings, and accept.
3. Open **⋮** > **Developer settings** and turn on **Unknown sources**.
4. If the app is missing in the car, check **Customize launcher** in the Android Auto settings.

### Settings

| Setting | What it does |
| --- | --- |
| **Skip buttons** | Sets the short and long skip lengths |
| **Play automatically** | Continues your last song when the app opens, Android Auto connects or Bluetooth connects. Bluetooth is off at first. |
| **Back button** | Sets whether back closes open folders one at a time |
| **Music folders** | Sets which folders the app uses |
| **About** | Shows the installed version, the license and the change log. It is at the very bottom. |

## Troubleshooting

| Problem | Fix |
| --- | --- |
| The app will not install | Check for Android 14 or newer, and allow your browser to install apps |
| Music is missing | Tick its folder in **Settings**, then wait a moment. The app looks for new files when it opens and every 2 minutes |
| Music access is off | Tap **Open settings** > **Permissions** and allow **Music and audio** |
| Bluetooth does not start music | In **Settings**, turn on Bluetooth under **Play automatically** and tick the device |
| The app is not in Android Auto | Check that **Unknown sources** is still on |
| Music stops when the screen is off | Allow background use in the phone's battery settings |

## Privacy and backups

- The app has no internet permission and collects nothing.
- It can read audio files, but not your photos, videos or documents.
- Uninstalling erases playlists and settings, but not your music. Export your playlists before
  changing phones.

## For developers

Open the project in Android Studio and press **Run**. See [CODE_GUIDE.md](CODE_GUIDE.md) for a tour of
the code and release builds, and [PLAN.md](PLAN.md) for how each feature should behave.

## License

Copyright (C) 2026 ProfessionalAmateur. Licensed under the
[GNU General Public License, version 3](LICENSE): free to use, change and share. If you share the app,
make its source code available under the same license. There is no warranty.

## Change log

| Version | What changed |
| --- | --- |
| 0.7.6 | The previous button restarts the song first on the lock screen, headphones and in the car too. Fixes for resuming in the car, play next and rotating the phone. |
| 0.7.5 | The previous button restarts the song first on the main player too. The delete box is smaller and shows the cover art. |
| 0.7.4 | Finds new files from other apps, such as podcast episodes, when the app opens and every 2 minutes. |
| 0.7.3 | The layout button shows the current layout: folders or one list. |
| 0.7.2 | The driving screen stays closed after you leave it. Settings opens fully on a phone without music. |
| 0.7.1 | On the driving screen, the previous button restarts the song first. The driving screen also opens for Android Auto. |
| 0.7 | Added this change log. |
| 0.6.2 | The previous button restarts the first song. A second back press closes the app. |
| 0.6.1 | Lined up the driving screen's playback bar with the play button. |
| 0.6 | Added the About screen. |
| 0.5.1 | Thicker playback bar and larger buttons on the driving screen. |
| 0.5 | Added the driving screen, a smoother scroll bar and a mark on partly ticked folders. Fixed bugs, and released under the GPLv3 license. |
| 0.4 | New RAD logo. |
| 0.3 | The back button asks before closing the app. |
| 0.2 | Easier first setup: Choose folders opens right at the folder list. |
| 0.1 | First version: folder playback, playlists, search, sleep timer, undo and Android Auto. |
