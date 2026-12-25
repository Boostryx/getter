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
| `ui` | App frame, screens, dialogs and themes. The browser's windows are in `browser/` | `GetterAppShell.kt`, `screens/` |

The scripts the browser adds to web pages are in `app/src/main/assets/scripts`, unit tests are in `app/src/test`, and library versions are in `gradle/libs.versions.toml`.

## Good to know

- New text shown in the app goes through `tr("...")`, with translations in `app/src/main/assets/i18n`.
- Changing a database table needs a higher database version and a migration, so people keep their downloads.
- Put new windows in their own function instead of growing `GetterAppShell`. Android 10 refuses to run debug builds when that function gets too big.

By contributing, you agree that your work is released under the [GPL-3.0](LICENSE). Only add code or assets from other projects if their license allows it, and list them in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
