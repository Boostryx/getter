# Getter

A free, ad-free Android download manager, BitTorrent client and ad-blocking browser with a built-in video grabber.

- Multi-connection file downloads with pause, resume, scheduling and speed limits
- BitTorrent and magnet links (libtorrent4j), with live playback in VLC while downloading
- Built-in browser with ad and popup blocking, plus a video finder powered by yt-dlp and FFmpeg
- No ads, no analytics, no tracking

**Download the app:** [Getter releases](https://github.com/Boostryx/getter-releases/releases/latest) (universal APK, Android 8.0+)

## Support

Getter is built and maintained by one student in their spare time. It is free and always will be. If it helps you, you can [donate on Gumroad](https://boostryx.gumroad.com/l/getter). Donations are optional and unlock nothing.

## Building from source

1. Install Android Studio (or JDK 17+ and the Android SDK).
2. Clone this repository and open the `android-app` folder.
3. Debug build:
   ```
   ./gradlew assembleDebug
   ```
4. Release build (optional): copy `keystore.properties.example` to `keystore.properties`, fill in your own keystore, then run `./gradlew assembleRelease`.

Builds you make yourself show a one-time "Unofficial build" notice, because they aren't signed with the official Getter key. Everything still works.

## Verifying an official APK

Official releases are signed with the Getter release key. Check an APK with:

```
apksigner verify --print-certs Getter-vX.Y.Z.apk
```

and compare the SHA-256 certificate digest with the one published on the [releases page](https://github.com/Boostryx/getter-releases). Each release also lists the APK's SHA-256 hash.

## License

Getter is licensed under the [GNU General Public License v3.0](LICENSE). You can use, study, change and share it, but any version you distribute must also be open source under GPL-3.0, keep the original copyright notices, and credit this project.

## Credits

- [yt-dlp](https://github.com/yt-dlp/yt-dlp) (Unlicense) and [youtubedl-android](https://github.com/yausername/youtubedl-android) (GPL-3.0): find and download videos
- [FFmpeg](https://ffmpeg.org/) (LGPL-2.1+ / GPL): joins video and audio, converts to MP3
- [libtorrent4j](https://github.com/aldenml/libtorrent4j) (MIT): BitTorrent engine
- Jetpack Compose, Room, WebKit and Kotlin Coroutines (Apache-2.0)
