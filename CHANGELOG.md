# Changelog

All notable changes to Getter are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added
- Getter shows up in Firefox and other apps that can hand downloads to another app. In Firefox, turn on "External download manager" in its settings.
- One list of everything on a page: tap the icon next to the address in the browser to see its videos, music, documents, pictures and links. What plays is at the top with its real name, also songs of players like SoundCloud's, and you pick the quality right there. Filter, sort and search them, and download one or many at once. It replaces the "Download video" button that floated over pages.
- A small download button on the videos and players of a page, which opens the list with that video on top, or downloads it at once with "Download without asking". Drag it if it is in the way, or turn it off in Settings > Media Downloads.
- When a link you share or paste leads to a web page, Getter offers to look for a video on it, whatever the site.
- Download without asking: pick your preferred quality, or audio only, in Settings > Media Downloads and videos start in it right away. If a video doesn't have it, you choose as usual. The search runs in the background with a small notice, so you can go on browsing.
- Playlists and batches are one card in your downloads: see their progress, pause, resume, rename or delete them as a whole, or tap to see each download. You can also select downloads and group them yourself.
- A folder of its own for each file type, such as videos on the SD card and music in your Music folder: Settings > Save Folder > Folders by file type.
- Save only a part of a video or its sound: set a start and an end, and Getter loads just that part from most sites. Works for single videos, playlists, batches and direct links to video and sound files.
- Torrents through Real-Debrid and AllDebrid: open a magnet link or .torrent file, tap your service and pick the files. They come as normal downloads, and if the service has to load the torrent first, Getter waits for it.
- Record live streams: Getter records from now on until the stream ends or you tap "Stop and save". You choose how big a recording may get, and it stops by itself before your storage is full.
- "Later" for videos and playlists: add them to your downloads now and start them when you want.
- Choose the language of the sound when a video comes in several, or keep more than one in the same video.
- Subtitles of many more videos: also those that a stream or the page's player brings along.
- Save subtitles as files next to the video instead of inside it.
- Songs come with title, artist, album and cover for your music player. You can turn this off in Settings > Media Downloads.
- The support card in the settings has a new look and can be hidden with the cross. You can star Getter on GitHub, send feedback or donate. Getter asks for support in a window only once, after you have used it for a while, and never if you hid the card.
- Finished sound files show how good they are, such as "Opus · 129 kbps".
- Playlists and batches save sound in the best quality the site has. Pick M4A if your player needs it, or MP3 as before.
- Batch downloads take links to videos, playlists and YouTube channels too, all in one quality you pick. Links you already have are left unticked.
- When a download fails, Getter says in plain words what went wrong and what you can do. Tap the message to read all of it, see technical details and copy them for a report. The copied text has no links or file names.
- Sort and filter the results of a category in the Search tab: by size, seeders, length, year, type or source, whatever its results have.
- The browser fills the screen: Getter's tabs are gone while you browse, and the cross at the top left brings you back. Its two bars slide away with your finger and come back with it, without the jerk from before.
- Going back in the browser shows the last page at once, just as you left it.
- Downloads start without leaving the page or tab you are on.
- Getter can be your phone's browser: Settings > Browser > Default Browser. Web links from other apps open in it, and links to files go to the download window.
- Translate a page, print it or save it as a PDF, or put it on your home screen, all in the browser's menu.
- Fullscreen videos go on in a small window when you leave Getter.
- Pop-ups and redirects to ads are blocked much better from the start: the list "HaGeZi Pop-Up Ads" with about 75,000 domains comes with Getter and is on for everyone.
- Getter starts faster, and switching between its tabs is quicker and smoother. Each tab stays as you left it, with its place in the list, its filter and its search.
- With an encrypted DNS, the first page opens sooner, and so do sites you opened in the last three hours.
- Running downloads make the app work less, and it gives memory back when the phone runs short of it.
- Getter remembers what it found for a video link, so opening the same link again shows its qualities at once, also in the browser and after a restart. It searches again when the links have run out or you tap "Search again". Nothing is kept from Incognito tabs, and "Clear Browsing Data" deletes it.
- Browse without a history: Settings > Browser > Keep Browsing History.

### Fixed
- Strong ad lists such as HaGeZi Pro no longer make downloads disappear: files on servers they block load, and for pages Getter asks with "Allow once". If a site still doesn't work, switch the strong lists off for it in the shield window.
- Long error messages were cut off on download cards, and after two lines at the bottom of the screen on Android 12 and newer.
- APKs and other files are no longer taken for web pages when a server labels them wrongly.
- When a site refuses a download or the file is gone, Getter says so instead of calling it a web page, and you can still try to download it.
- Holding a link to a video in the browser and tapping "Download with Getter" finds the video instead of calling it a web page.
- Videos from some web pages are no longer saved without their sound.
- "Open page" no longer leads back to the same window again and again.
- Files saved to an SD card or another picked folder are sorted into Video, Music and so on again, and playlists and torrents keep their folders there.
- Some servers refused downloads started in Getter's browser.
- A file whose name is taken becomes "film (1).mkv" instead of "film.mkv (1)", which players didn't recognise.
- YouTube videos that started right after they were found could fail with "Download link expired".
- Links you paste, share or add in a batch use your sign-ins from Getter's browser, so members-only files no longer fail with error 403. Turn this off with "Use my browser sign-in" in Settings > Media Downloads.
- Sites that hand out a cookie on the way to the file and want it back no longer refuse the download.
- When a site's storage is switched off, Getter says so instead of calling the link expired.
- When a download is passed on to another server of the same site, Getter no longer sends it logins and cookies that belong to the first one.
- Videos with ad breaks or other changes in the middle are saved whole instead of being cut at the first one.
- A video with pieces that the server doesn't have says so on its card instead of looking complete, and error pages no longer end up inside videos.
- The last seconds of a stream that ends just as you start the download are no longer missing.
- Some servers send the whole file for every piece of a video. Getter now loads it once, instead of using many times the data and saving a broken video.
- A recording can be saved even if Getter was closed right after it began.
- A sign-in page is no longer saved as a PDF, ZIP or other file, and links without a file no longer give an empty one.
- Finished videos that a site doesn't mark as finished can be downloaded instead of being called live broadcasts.
- Videos that a page loads in the background are found in the browser.
- Songs on many music sites are found in the browser, with their names, even before you play them.
- Videos with their main language inside the picture file no longer get another language instead.
- Tapping the address bar in the browser selects the whole address, so typing replaces it.
- Sound files are saved as sound, whatever their link looks like, and MP3s are no longer converted again.
- When no video is found behind a link, a button opens the page in Getter's browser, where most videos are found once they play.
- Long downloads, torrents and seeding no longer stop after 6 hours in the background on Android 15 and newer.
- The download notification no longer shows a finished download as still running, or stays after a paused download was deleted.

## [1.1.0] - 2026-12-28

Everything from 1.1.0-beta.1 below, and:

### Added
- Backup & Restore in Settings: save your settings, search sources, bookmarks and the lists of your downloads and torrents to a file, and bring them back on a new phone or after reinstalling. Passwords and keys are only included if you switch that on.
- Automatic light and dark: Getter can change together with your phone, and you pick the light and the dark theme yourself.
- Material You: Getter can take its colors from your wallpaper, on Android 8.1 and newer. It also works on phones that only give apps a standard blue.
- Filter lists for the browser's ad blocker: tap the shield and pick from HaGeZi, OISD, AdGuard and StevenBlack, or add the link to any other list. They stay up to date on Wi-Fi.
- Website logins: when a server asks for a username and password, such as a home server, sign in once and Getter downloads from it and remembers the login if you want. Saved logins are encrypted on your phone, only sent to their own site, and listed in Settings.
- Subtitles for videos: when a site has them, pick one or more languages in the Download video window. They are saved inside the video, and Getter remembers your languages.
- Links to Getter's source code and license in Settings > About & App Updates.
- Lite mode for websites that lag or crash: tap the shield in the browser and turn it on for that site. It switches off 3D graphics, blur and endless animations.

### Changed
- The app icon that matches your theme is now a tile in the theme's color, so it can be seen on a dark wallpaper.
- Checking a finished download against a website's checksum is easier: paste it in the download's details and Getter compares it right away. SHA-1 and SHA-512 work too.
- The video tools are checked for updates every day instead of every few days, also when you only open Getter.
- Several finished downloads are shared together instead of one after the other.
- "Grab Page Links" only ticks links to files. The other pages of the site are still in the list, below the files.
- The "Download video" button in the browser can be dragged out of the way, or hidden on a page with its X.
- The question before a website opens another app shows where the link leads.

### Fixed
- A pasted checksum with a file name or "sha256:" next to it is no longer reported as a mismatch.
- The Download button in the Download video window can be reached with the phone on its side.
- Very small files, and the end of some larger ones, no longer fail while a speed limit is on.
- Downloads from servers that say they can resume but can't no longer fail.
- A new download no longer takes over a paused one because their names are alike, such as a movie and its subtitles.
- "Redownload" works for files saved in a folder you picked, and for scheduled downloads.
- A name you typed is kept when Getter is closed before the download starts.
- Web pages ending in .htm can be downloaded, and a missing file is reported at once.
- Finished downloads can no longer be scheduled, which showed them as paused.
- Changing only the upper or lower case of a file name works.
- Seeding that stopped on mobile data goes on when Wi-Fi is back.
- A torrent that can't be loaded shows an error instead of "Downloading" forever.
- Subtitles and other files Android doesn't know keep their file ending when you download them in the browser.
- Results from FOSS Torrents in Search can be downloaded again. The site had moved its files.
- A new download shows up at the top of the list right away.
- Links collected from a page are sorted by the file behind them, so videos are listed under Media.
- When a torrent finishes on mobile data, the notification comes and the full size is shown.
- The safety scan of a torrent with many programs no longer leaves out the most dangerous file.
- A crash when a torrent was removed while Getter was still reading its files.
- Rare crashes in the list of peers, the video qualities and restored bookmarks.
- A link shared to Getter no longer opens again when you come back to the app later.
- Some messages were always in English.
- Some websites, such as ones with a Christmas look, no longer freeze and crash Getter on phones with an older graphics driver.
- Websites open quickly on mobile networks where one kind of internet address doesn't answer, instead of timing out.
- With encrypted DNS on, some websites showed "Webpage not available" when they were the first page after starting Getter.
- Duplicate File Alerts also work for videos from "Find Video" and the browser.
- When no video is found, the message fits the reason and no longer gives advice that can't help, such as for copy-protected videos.
- When a link leads to a web page instead of a file, Getter offers to open the page instead of starting a download that fails.
- "Add Anyway" is no longer offered for magnet links that are incomplete, where it did nothing.
- MP4 is chosen over OGV when a site has a video in both.
- Several videos with the same title on one page can be told apart.
- Settings switches are read out with their name by screen readers, and a tap on the text works too.
- The keyboard closes when a search starts, so it no longer covers the results.
- A website that crashes Getter is no longer opened again by itself at the next start, which crashed it over and over. You choose how to open it.

## [1.1.0-beta.1] - 2026-12-26

### Added
- A Search tab that finds apps, books, scientific papers, videos, music, pictures and torrents in one search and downloads them. It searches F-Droid, GitHub, Open Library, arXiv, the Internet Archive, YouTube, SoundCloud, Wikimedia Commons, Openverse and FOSS Torrents, or the web in Getter's browser. Searches go straight to these sites, and only when you search.
- Your own torrent sites in Search: add one with a tap from a list of sites that need no account, open a site's file, or paste a link to one or to your own Jackett or Prowlarr. Getter tries it first, and a short guide in the app shows how it works.
- When a torrent site wants to see that you're human, you can do its check in a small window, and Getter then searches the site.

### Changed
- New installs look up site addresses through Cloudflare's encrypted DNS. The setup window says so and has a switch to turn it off. If you update, your DNS setting stays as it is.
- When a network blocks the encrypted DNS you chose, sites no longer wait several seconds for it each time.
- The app's standard font is now Chakra Tech. A font you picked yourself stays, and you can change it in Settings.
- Torrents with videos or music no longer switch on Sequential Download by themselves. Playing one while it downloads still does.
- SoundCloud links now open about three times faster.
- YouTube qualities now appear several times faster, and most other video sites take less time too.
- Some sites that turn downloaders away, such as Bandcamp, now work: Getter reads the page with the phone's browser engine when a site refuses the normal connection.
- With the phone on its side, the "New download" button now floats at the bottom right, so the tabs have more room.

### Removed
- A Wi-Fi permission that Getter never used.

### Fixed
- In the browser, taps could land on the wrong spot, and big pages jumped, froze or showed an empty strip while the bars slid away or came back.
- The keyboard covered the field being typed into on a web page.
- The keyboard could "correct" a link typed into New Download or Add Torrent into a different address.
- Resized pictures from Wikipedia and Wikimedia Commons could fail to download.
- Videos from some sites, such as TED, were saved without sound.
- Many Vimeo videos asked for a sign-in they don't need. Copy-protected ones now say so at once.
- The video tools could stay out of date for days if Getter was closed soon after using them for the first time.
- Some files saved from websites, such as edited images, were named "download" instead of their real name.
- The browser's Shield missed popups opened through hidden links.
- The downloads list could show an old status for a moment, or briefly drop a new download or bring back a deleted one.
- A speed limit, priority or pause set right after adding a download could be lost.
- In Hindi, headers such as "डाउनलोड" were cut off with "…" or broke into two lines.
- Torrents downloaded in order could stop for a minute soon after starting, or between files.

### Security
- Updated four older libraries used for video downloads, which had known security holes.

## [1.0.3] - 2026-12-25

### Changed
- Country flags for torrent peers are now off by default, because finding them sends the peers' IP addresses to ip-api.com. You can turn them on in Settings > Torrents.

### Fixed
- Country flags for torrent peers never showed up, even though the addresses were sent.

## [1.0.2] - 2026-12-24

### Fixed
- With an encrypted DNS such as Cloudflare chosen, app updates and downloads failed when one of a site's addresses didn't answer. Getter now tries the other ones.

## [1.0.1] - 2026-12-24

### Fixed
- Deleting a torrent together with its files could also delete other files in a folder with the same name. Only the torrent's own files are deleted now.
- Downloads that dropped to 0 speed until you paused and resumed them now reconnect by themselves.
- With several downloads running, one that stalled could hold the others at 16 KB/s.
- Videos and sounds in the browser no longer start by themselves. They play when you tap them.
- Other apps on the phone can no longer use Getter's encrypted DNS and proxy connection.
- One torrent message was always shown in English.

### Added
- App icon choice in Settings > Appearance: Getter's logo, or an icon that matches your theme.

### Changed
- New side bar on tablets and in landscape: tabs with more room, and a tall highlight that glides between them.
- Settings keep a comfortable width on wide screens.
- File names have more room on completed downloads.

## [1.0.0] - 2026-12-24

First public release.

### Added
- Download manager with up to 32 connections per file, pause and resume, queue, scheduler and speed limits.
- BitTorrent client with magnet links, and playback in VLC while a file is still downloading.
- Built-in browser that blocks ads, popups and click traps, with Incognito tabs, bookmarks and a video finder.
- Video and playlist downloads powered by yt-dlp and FFmpeg.
- Encrypted DNS, HTTP and SOCKS5 proxy support, and a safety scan for downloaded files.
- 13 themes, a choice of fonts, and 10 languages.
- In-app updates with SHA-256 verification.

[1.0.1]: https://github.com/Boostryx/getter/releases/tag/v1.0.1
[1.0.0]: https://github.com/Boostryx/getter/releases/tag/v1.0.0
