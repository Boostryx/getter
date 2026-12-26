# Contributing to Getter

Bug reports, ideas and pull requests are welcome.

- **Bugs and ideas:** use the [issue forms](https://github.com/Boostryx/getter/issues/new/choose).
- **Security problems:** report them privately, see [SECURITY.md](SECURITY.md).

## Pull requests

1. For anything bigger than a small fix, open an issue first so we can agree on the idea.
2. Fork the repository and create a branch from `main`.
3. Build and test. See [Building from source](README.md#building-from-source):
   ```
   ./gradlew testDebugUnitTest assembleDebug
   ```
4. Keep each pull request to one change, and say what you tested it on.

## Where things are

Getter is a single Kotlin app module with a Jetpack Compose UI. The code is in `app/src/main/java/com/getter`:

| Folder | What it does | Start with |
| --- | --- | --- |
| `core` | Downloads, scheduling, speed limits, network, settings, app updates | `DownloadManagerCore.kt` |
| `media` | Finds and downloads videos with yt-dlp and FFmpeg | `MediaExtractor.kt`, `MediaDownloader.kt` |
| `torrent` | Torrents, and streaming them while they download | `TorrentEngineManager.kt` |
| `browser` | Ad blocking, tabs and saving files from web pages | `AdBlockEngine.kt`, `TabManager.kt` |
| `data` | Room database for downloads and torrents | `DownloadDatabase.kt` |
| `service` | Background service, notifications and alarms | `DownloadForegroundService.kt` |
| `search` | The Search tab's sources and how their results are ordered | `SearchSession.kt`, `SearchRanking.kt` |
| `ui` | App frame, screens, dialogs and themes. The browser's windows are in `browser/` | `GetterAppShell.kt`, `screens/` |

The scripts the browser adds to web pages are in `app/src/main/assets/scripts`, Getter's additions to yt-dlp are in `app/src/main/assets/ytdlp`, unit tests are in `app/src/test`, download and torrent tests that need a device are in `app/src/androidTest`, and library versions are in `gradle/libs.versions.toml`.

The download engine is one object, `DownloadManagerCore`. That file holds its shared state, the queue, and adding, pausing and deleting downloads. The rest of the engine is next to it in `core`:

| File | What it does |
| --- | --- |
| `DownloadRunner.kt` | Runs one download from the first request to the finished file |
| `MultiConnectionTransfer.kt`, `SingleConnectionTransfer.kt` | Fetch the bytes, retry and resume |
| `RemoteProbe.kt` | Asks the server for the size, name and type of a file |
| `DownloadStorage.kt`, `DownloadNames.kt` | Folders, files and safe file names |
| `DownloadPolicy.kt`, `DownloadSpeedLimits.kt`, `DownloadSchedule.kt` | Wi-Fi and data rules, speed limits, timed downloads |
| `MediaDownloads.kt`, `DownloadStreaming.kt` | Video downloads, and watching a file while it downloads |

The torrent engine is built the same way around `TorrentEngineManager`, on top of libtorrent. The rest of it is next to it in `torrent`:

| File | What it does |
| --- | --- |
| `TorrentMonitor.kt` | Checks running torrents every second or two and updates what the app shows |
| `TorrentSource.kt` | Reads torrent files and gets the file list of magnet links |
| `TorrentPriorities.kt` | Which files and pieces to download first |
| `TorrentStorage.kt` | Save folders, copying finished files to Downloads, deleting them |
| `TorrentStreaming.kt`, `TorrentStreamServer.kt` | Watching a file while it downloads |
| `TorrentTrackersAndPeers.kt` | Lists of trackers and peers |
| `TorrentPolicy.kt`, `TorrentSpeedLimits.kt`, `TorrentSchedule.kt`, `TorrentSettings.kt` | Wi-Fi, data and seeding rules, speed limits, timed torrents, session settings |

## Good to know

- After changing the download or torrent engine, run its tests on a connected device or emulator with `./gradlew connectedDebugAndroidTest`. They use the debug version of the app, which is removed afterwards.
- New text shown in the app goes through `tr("...")`, with translations in `app/src/main/assets/i18n`.
- Changing a database table needs a higher database version and a migration, so people keep their downloads.
- Put new windows in their own function instead of growing `GetterAppShell`. Android 10 refuses to run debug builds when that function gets too big.

By contributing, you agree that your work is released under the [GPL-3.0](LICENSE). Only add code or assets from other projects if their license allows it, and list them in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
