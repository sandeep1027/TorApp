# TorPlayer

TorPlayer is an Android app that finds torrents, downloads them, and plays the videos, all on your device. It has no accounts, no ads, no analytics and no server of its own.

[Download the latest release](https://github.com/sandeep1027/TorApp/releases/latest) · Android 8.0 or later · phones, tablets and Android TV

<p>
  <img src="docs/screenshots/home.png" width="240" alt="Home screen with saved searches, continue watching, favourites and recent additions">
  <img src="docs/screenshots/search.png" width="240" alt="Search results with a best match and stream and download buttons">
  <img src="docs/screenshots/library.png" width="240" alt="Library shown as a grid of posters with watched progress">
</p>
<p>
  <img src="docs/screenshots/detail.png" width="240" alt="Details of a search result with Stream and Download">
  <img src="docs/screenshots/downloads.png" width="240" alt="Downloads with progress">
  <img src="docs/screenshots/settings.png" width="240" alt="Settings grouped into sections">
</p>

The built-in player:

<img src="docs/screenshots/player.png" width="740" alt="Video player with playback controls">

On tablets and wider screens, details sit beside the list:

<img src="docs/screenshots/tablet.png" width="740" alt="Tablet layout with search results and the selected result side by side">

*The titles and artwork in these screenshots are made up for illustration.*

## Features

### Search
- Searches eight sources at once: FitGirl, YTS, EZTV, Nyaa, SubsPlease, The Pirate Bay (films and TV) and BitTorrented. Results appear as each source answers.
- Categories for games, films, TV and anime, with one sheet for quality, sorting, living torrents only and words in the title.
- A suggested **best match** for what you typed.
- **Saved searches**, one tap away on Home and Search.
- 1337x and ext.to open in an in-app browser, where you pass any check yourself and pick a magnet link or torrent file.
- Add a magnet link from the clipboard, or open a `.torrent` file.
- **Encrypted DNS** (optional, off by default): Cloudflare, Google, Quad9 or your own DNS over HTTPS address, which can open sites blocked by DNS.

### Stream and download
- **Stream** films and series while they download, or **download** them for later.
- Choose which files to fetch, and which episode of a season pack to watch.
- Queue, pause, resume, reorder and schedule downloads.
- Speed limits for everything or per torrent, seeding limits, and Wi-Fi-only or charging-only rules.
- **VPN only** (optional): torrents and direct downloads move only through a VPN.
- A warning before a download that will not fit, and an explanation when one is stuck.
- Torrent details with files, trackers and peers.
- Swipe a download to pause or remove it, with Undo, or press and hold to select several.

### Watch
- Built-in player with gestures, subtitles (file, embedded or searched online), audio tracks, speed, resize, sleep timer, picture in picture and background playback.
- Controls on the lock screen, headsets and car systems. Playback pauses for calls and other audio.
- **Continue watching** remembers where you stopped.
- Use another installed player instead, or play on another device on your Wi-Fi.

### Library
- A poster grid or a list, grouped by show if you like, with watched progress.
- Favourites, search and sorting, and sharing or removing several items at once.
- Export to a folder you choose or to `Downloads/TorPlayer`.
- Optional clean-up of watched or old items.

### Follow series
- Watchlist rules and RSS feeds that queue new matches, even while the app is closed.
- Air dates of recent and coming episodes.

### Make it yours
- Dark, light or system theme, pure black for OLED screens, and wallpaper colours on Android 12 and later.
- Side navigation and two columns on tablets and sideways phones; remote control support on Android TV.
- English, Spanish, French and Hindi.
- Backup and restore of downloads, history, settings, favourites and saved searches.
- Statistics, and update checks that verify each download before installing it.

## Install

1. Open the [latest release](https://github.com/sandeep1027/TorApp/releases/latest).
2. Download the file for your device:

   | File ending | Use it on | Size |
   |---|---|---|
   | `arm64-v8a.apk` | Most phones and TV boxes | about 33 MB |
   | `x86_64.apk` | Emulators and x86 devices | about 34 MB |
   | `all-universal.apk` | If you are not sure | about 50 MB |

3. Open the file and allow your browser or file manager to install apps when Android asks.

Only 64-bit devices are supported. The app offers later versions itself.

## Using it

1. Search, then tap a result.
2. Choose **Stream** to watch now or **Download** to keep it.
3. Follow progress under **Downloads**. Finished items move to the **Library**.

Downloads are stored in the app's own folder (`Android/data/com.torapp/files/Download`), which needs no storage permission. Uninstalling the app deletes them, so export anything you want to keep.

### Optional services

Each needs your own key, added under **Settings → Online services**. Keys are encrypted on the device and left out of backups unless you choose to include them.

| Service | Adds |
|---|---|
| [TMDB](https://www.themoviedb.org/) | Posters, descriptions and episode air dates |
| [OpenSubtitles](https://www.opensubtitles.com/) | Online subtitle search |
| TorBox or Real-Debrid | Streaming and downloading through your debrid account (off by default) |

This product uses the TMDB API but is not endorsed or certified by TMDB.

## Privacy and legal

- TorPlayer does not host, upload or index any content. It queries public indexes and joins the BitTorrent network directly from your device.
- **Downloading or sharing copyrighted material may be illegal where you live. You are responsible for what you download and share.**
- The sites you search see your requests, and other peers see your torrent traffic and IP address. VPN only covers torrents and direct downloads, not searches, posters, account calls or the in-app browser.
- With encrypted DNS on, the service you choose sees the site names looked up. It covers the app's web requests and browser, not torrent peers or trackers.
- Streaming uses a server that only your device can reach. "Play on another device" shares one item on your local network behind a random code, until you stop it.
- The last crash report and the engine log stay on the device, with links, paths and keys removed. Nothing is sent unless you share it.
- TorPlayer is distributed as an APK and is not on Google Play.
- TorPlayer is not affiliated with the Tor Project and does not route traffic through the Tor network.

## Build from source

You need JDK 17 or later and the Android SDK (platform 35). If Gradle cannot find the SDK, set `sdk.dir` in `local.properties`.

```sh
./gradlew :core:test            # unit tests
./gradlew :app:assembleDebug    # debug APKs in app/build/outputs/apk/debug/
./gradlew :app:lintDebug        # Android lint
```

Release builds are signed with the keystore named in `~/.gradle/torapp-signing.properties`, which is kept outside this repository.

When publishing a release, attach all three APKs and keep the processor name in each file name, so that the in-app updater picks the right one.

## How it is built

Kotlin, Jetpack Compose and Material 3, with [libtorrent4j](https://github.com/aldenml/libtorrent4j) for torrents and Media3 ExoPlayer for playback.

| Module | Contents |
|---|---|
| `:core` | Plain Kotlin without Android code: sources, search, magnet links, release names, formatting and their tests |
| `:app` | Android app: screens, download queue, torrent engine, player, local stream server and background work |

The package name is `com.torapp`, from the app's earlier name, TorApp.

## Credits and licence

Developed by [sandeep](https://github.com/sandeep1027).

- Inspired by [torlink](https://github.com/baairon/torlink) by baairon. TorPlayer is a separate Android implementation.
- Built with [libtorrent4j](https://github.com/aldenml/libtorrent4j) and [libtorrent](https://libtorrent.org), AndroidX Media3 and Jetpack Compose, and [OkHttp](https://square.github.io/okhttp/).
- This product uses the TMDB API but is not endorsed or certified by TMDB.

There is also a version for [iPhone and iPad](https://github.com/sandeep1027/TorPlayer-iOS).

Released under the [MIT licence](LICENSE).
