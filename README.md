<div align="center">

<picture>
  <source media="(max-width: 640px)" srcset="docs/assets/banner-small.svg" />
  <img src="docs/assets/banner.svg" width="100%" alt="Getter. Downloads, torrents and videos in one free app." />
</picture>

<br />

**A fast, free download manager for Android, with a built-in torrent client, ad-blocking browser, video downloader and search.**

No ads. No tracking. No paywalls.

[![Latest release](https://img.shields.io/github/v/release/Boostryx/getter?style=flat-square&labelColor=101a2d&label=latest&color=7C83FD)](https://github.com/Boostryx/getter/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Boostryx/getter/total?style=flat-square&labelColor=101a2d&label=downloads&color=2D87FF)](https://github.com/Boostryx/getter/releases)
[![Build](https://img.shields.io/github/actions/workflow/status/Boostryx/getter/build.yml?branch=main&style=flat-square&labelColor=101a2d&label=build)](https://github.com/Boostryx/getter/actions/workflows/build.yml)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square&labelColor=101a2d&logo=android&logoColor=white)](#install)
[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue?style=flat-square&labelColor=101a2d)](LICENSE)

<br />

<a href="https://github.com/Boostryx/getter/releases/latest"><img src="docs/assets/button-download.svg" alt="Download APK" height="64" /></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.getter%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FBoostryx%2Fgetter%22%2C%22author%22%3A%22Boostryx%22%2C%22name%22%3A%22Getter%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D"><img src="docs/assets/button-obtainium.svg" alt="Get it on Obtainium" height="64" /></a>
<a href="https://boostryx.gumroad.com/l/getter"><img src="docs/assets/button-support.svg" alt="Support Getter" height="64" /></a>

<br />

[Screenshots](#screenshots) · [Features](#features) · [Install](#install) · [Permissions](#permissions) · [Verify](#verify-your-download) · [Build](#building-from-source) · [Report a bug](#report-a-bug) · [Credits](#credits)

</div>

---

## Screenshots

<div align="center">

<img src="docs/screenshots/1-connections.webp" width="49%" alt="Nerd Mode showing one download split into 32 connections, each with its own progress bar." />
<img src="docs/screenshots/2-video.webp" width="49%" alt="Video found on a web page, with a choice of qualities from 1080p60 to 480p." />
<img src="docs/screenshots/3-search.webp" width="49%" alt="Search box with apps, books, videos, music, pictures and torrents." />
<img src="docs/screenshots/4-torrents.webp" width="49%" alt="Two torrents downloading, each with a Stream Now button." />
<img src="docs/screenshots/5-resume.webp" width="49%" alt="A download at 76 percent, with pause, resume and Stream Now." />
<img src="docs/screenshots/6-shield.webp" width="49%" alt="Ad and Popup Shield with 37 trackers blocked and a filter list of 241,830 domains." />
<img src="docs/screenshots/7-debrid.webp" width="49%" alt="Debrid settings with a field for the Real-Debrid key." />
<img src="docs/screenshots/8-themes.webp" width="49%" alt="Getter in six of its dark and light themes." />

<sub>Tap an image to see it full size. The film shown, Big Buck Bunny, is © Blender Foundation, <a href="https://creativecommons.org/licenses/by/3.0/">CC BY 3.0</a>.</sub>

</div>

---

## Features

**Fast downloads**
- Splits each file into up to 32 connections
- Pause and resume anytime, even after closing the app
- Stream videos in VLC while they download
- Queue, batch import, scheduler and per-download speed limits
- Checks finished files against a website's checksum

**Debrid support**
- Works with your own Real-Debrid or AllDebrid account
- Links from Rapidgator, 1Fichier, Mega, Turbobit, Nitroflare and 15 other file hosts download through it automatically
- Magnet links and .torrent files can go through it too, or use the built-in torrent client
- Add your key in **Settings > Network, Schedule & Advanced**

**Search**
- Finds apps, books, papers, videos, music, pictures and torrents in one search, and downloads them
- Asks F-Droid, GitHub, Open Library, arXiv, the Internet Archive, YouTube, SoundCloud, Wikimedia Commons, Openverse and FOSS Torrents directly
- Add your own torrent sites from a list, with a link, or through your own Jackett or Prowlarr

**Torrents and magnet links**
- Built-in BitTorrent client with DHT, PEX and encryption
- Stream torrent videos as they download, with sequential mode
- Stop seeding automatically at a set ratio or on mobile data

**Browser and video downloader**
- Blocks ads, popups and invisible click traps, with filter lists such as HaGeZi, OISD and AdGuard
- Finds videos and playlists on a page and downloads them in the quality you pick, using yt-dlp and FFmpeg
- Saves subtitles inside the video, in the languages you choose
- Incognito tabs, bookmarks, and a Lite mode for heavy websites

**Private and safe**
- No ads, no analytics, no tracking
- Scans downloaded files and warns about risky ones
- Encrypted DNS (Cloudflare, Google, AdGuard, Quad9), HTTP and SOCKS5 proxies
- Wi-Fi-only mode and daily mobile data caps
- Website logins, encrypted on your phone

**Customisable**
- Material 3 design with 13 dark, light and AMOLED themes, your own colour, or Material You colours from your wallpaper
- Light and dark theme that change together with your phone
- Backup and restore of settings, bookmarks and lists
- Choice of fonts, phone and tablet layouts, 10 languages
- Nerd Mode for live connection stats, latency, CDN and raw HTTP headers

---

## Install

1. Download `Getter-vX.Y.Z.apk` from the [latest release](https://github.com/Boostryx/getter/releases/latest).
2. Open the file. If Android asks, allow **Install unknown apps** for your browser or file manager.
3. Tap **Install**.

> [!NOTE]
> Getter isn't on Google Play, so Play Protect may say the developer is unrecognized. Make sure the APK came from this page, then tap **More details > Install anyway**.

**With Obtainium:** [Obtainium](https://github.com/ImranR98/Obtainium) installs apps straight from their GitHub releases and tells you about new versions. With it installed, open [this link](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.getter%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FBoostryx%2Fgetter%22%2C%22author%22%3A%22Boostryx%22%2C%22name%22%3A%22Getter%22%2C%22preferredApkIndex%22%3A0%2C%22additionalSettings%22%3A%22%7B%5C%22autoApkFilterByArch%5C%22%3Atrue%7D%22%7D) on your phone and confirm. Getter is added with the right settings, and you get the smaller APK for your device. You can also paste `https://github.com/Boostryx/getter` into Obtainium's **Add App** page.

**Requirements:** Android 8.0 or newer. The universal APK works on all phones and tablets. Smaller per-CPU files (`arm64-v8a`, `armeabi-v7a`, `x86_64`) are listed under each release.

**Updating:** Getter checks for new versions and offers them in the app (**Settings > About & App Updates**). Updates install over the old version and keep your downloads and settings.

**Recommended:** [VLC for Android](https://play.google.com/store/apps/details?id=org.videolan.vlc) for streaming videos while they download.

---

## Permissions

Getter never asks for your location, contacts, camera or microphone.

| Permission | Why Getter needs it |
| --- | --- |
| Internet, network state | Download files, and follow your Wi-Fi-only and mobile data settings |
| Notifications (Android 13+) | Show progress, with pause and cancel buttons |
| Storage (Android 10 and older) | Save files to your Download folder. Newer versions don't need it |
| Foreground service, wake lock | Keep transfers running while the screen is off |
| Ignore battery optimization | Stop Android from pausing long downloads. Optional |
| Exact alarms (Android 12+) | Start scheduled downloads on time. Optional |
| Run at startup | Set your schedules again after a restart, and continue interrupted downloads |
| Install apps | Install Getter updates you accept, and APKs you download and open |

---

## Verify your download

Every release lists the SHA-256 of each APK in its notes. To check your copy:

```powershell
# Windows
certutil -hashfile Getter-vX.Y.Z.apk SHA256
```

```bash
# macOS / Linux
sha256sum Getter-vX.Y.Z.apk
```

All official releases are signed with the same key. Check an APK with `apksigner verify --print-certs Getter-vX.Y.Z.apk`. The certificate SHA-256 is:

```
b54c2520283b1e205c5637656ff322e58364caa2151fd9294c9275d74fa012ee
```

---

## Building from source

1. Install Android Studio, or JDK 17+ and the Android SDK.
2. Clone this repository and open its root folder.
3. Debug build:
   ```
   ./gradlew assembleDebug
   ```
4. Release build (optional): copy `keystore.properties.example` to `keystore.properties`, fill in your own keystore, then run `./gradlew assembleRelease`.

Builds you make yourself show a one-time "Unofficial build" notice, because they aren't signed with the official Getter key. Everything still works.

To prepare release files (per-CPU and universal APKs, `version.json`, checksums and notes) run `./gradlew prepareGitHubRelease`.

---

## Report a bug

Found a bug, stall or layout glitch? [Open an issue](https://github.com/Boostryx/getter/issues/new/choose) and include:

1. Your phone model and Android version
2. Your Getter version (shown in **Settings > About & App Updates**)
3. Steps to reproduce, plus screenshots if you can

Feature ideas are welcome too. For security problems, see the [security policy](SECURITY.md). To help with the code, read [CONTRIBUTING.md](CONTRIBUTING.md).

---

## Supporters

Getter is built and maintained by one developer in their spare time. It is free, and every feature is available to everyone. If it helps you, you can [support it on Gumroad](https://boostryx.gumroad.com/l/getter). Donations are optional and unlock nothing.

Thank you to everyone who chose to be listed:

<!-- SUPPORTERS:START -->
_No names yet. You could be the first!_
<!-- SUPPORTERS:END -->

[See every supporter](SUPPORTERS.md)

---

## Credits

| Project | Used for | License |
| --- | --- | --- |
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [youtubedl-android](https://github.com/yausername/youtubedl-android) | Video extraction | Unlicense / GPL-3.0 |
| [FFmpeg](https://ffmpeg.org/) | Merging audio and video, MP3 conversion | LGPL-2.1+ / GPL |
| [libtorrent4j](https://github.com/aldenml/libtorrent4j) | Torrent engine | MIT |
| [jsoup](https://github.com/jhy/jsoup) and [SnakeYAML Engine](https://bitbucket.org/snakeyaml/snakeyaml-engine) | Reading the pages and site files of added search sources | MIT / Apache-2.0 |
| Jetpack Compose, Room, WebKit and Kotlin Coroutines | UI, storage, browser and concurrency | Apache-2.0 |
| [Mister Download Manager](https://github.com/anefzaoui/misterdownloadmanager) | Browser link capture script and file-type list (adapted) | GPL-3.0-or-later |
| Barlow, Chakra Petch, JetBrains Mono, Montserrat, Orbitron, Poppins and Space Grotesk | App fonts | [OFL-1.1](licenses/fonts) |

Copyright notices and details are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

Getter is free software under the [GNU General Public License v3.0](LICENSE). You can use, study, change and share it. Any version you distribute must also be open source under GPL-3.0, keep the original copyright notices, and credit this project.
