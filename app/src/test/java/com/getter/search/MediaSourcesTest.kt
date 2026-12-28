package com.getter.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Music, pictures, papers and torrents. */
class MediaSourcesTest {
    @Test
    fun arxivIsAskedOnlyForWordsItKeeps() {
        assertEquals("ti:attention AND ti:all AND ti:you AND ti:need", ArxivSource.titleQuery("Attention is all you need"))
        assertEquals("ti:covid AND ti:19", ArxivSource.titleQuery("covid-19"))
        assertNull(ArxivSource.titleQuery("to be or not to be"))
    }

    @Test
    fun arxivPapersAreRead() {
        val paper = ArxivSource.parseSearch(
            """<?xml version='1.0' encoding='UTF-8'?>
            <feed xmlns="http://www.w3.org/2005/Atom"><title>arXiv Query</title>
              <entry>
                <id>http://arxiv.org/abs/1706.03762v7</id>
                <title>Attention Is All
                  You Need</title>
                <published>2017-06-12T17:57:34Z</published>
                <summary>  The dominant models &amp; more. </summary>
                <author><name>A One</name></author><author><name>B Two</name></author><author><name>C Three</name></author><author><name>D Four</name></author>
              </entry>
              <entry><title>No address</title></entry>
            </feed>"""
        ).single()
        assertEquals("Attention Is All You Need", paper.title)
        assertEquals("A One, B Two, C Three …", paper.subtitle)
        assertEquals(2017, paper.year)
        assertEquals("The dominant models & more.", paper.summary)
        assertEquals("https://arxiv.org/abs/1706.03762v7", paper.pageUrl)
        assertEquals("https://arxiv.org/pdf/1706.03762v7", paper.files.single().url)
        assertEquals("Attention Is All You Need.pdf", paper.files.single().fileName)
    }

    @Test
    fun answersThatAreNotPlainXmlAreRefused() {
        assertThrows(SearchException::class.java) { xmlElements("""<!DOCTYPE a [<!ENTITY x SYSTEM "file:///etc/hosts">]><a>&x;</a>""", "a") }
        assertThrows(SearchException::class.java) { xmlElements("<html><p>Down for maintenance", "item") }
    }

    private fun commons(vararg files: String) = """{"query": {"pages": [${files.joinToString()}]}}"""

    private fun picture(index: Int, name: String, width: Int, height: Int, preview: String, licence: String = "CC BY-SA 4.0") =
        """{"index": $index, "title": "File:$name", "imageinfo": [{"size": 5000, "width": $width, "height": $height, "mime": "image/x",
           "url": "https://upload.wikimedia.org/a/$name?utm_source=x", "thumburl": "https://thumb.wikimedia.org/a/$name/$preview?utm_source=x",
           "descriptionurl": "https://commons.wikimedia.org/wiki/File:$name",
           "extmetadata": {"LicenseShortName": {"value": "$licence"}, "Artist": {"value": "<a href=\"//x\">Ann &amp; Bo</a>"}}}]}"""

    @Test
    fun picturesOfferTheOriginalAndOneThatFitsAScreen() {
        val found = CommonsSource.parsePictures(
            commons(picture(2, "Small.png", 800, 600, "500px-Small.png", "CC0"), picture(1, "Big_tiger.jpg", 6000, 4000, "500px-Big_tiger.jpg"))
        )
        assertEquals(listOf("Big tiger", "Small"), found.map { it.title })
        val big = found.first()
        assertEquals("Ann & Bo", big.subtitle)
        assertEquals(FreeMark.FREE_TO_SHARE, big.freeMark)
        assertEquals(listOf("6000 × 4000", "1920 × 1280"), big.files.map { it.label })
        assertEquals("https://upload.wikimedia.org/a/Big_tiger.jpg", big.files[0].url)
        assertEquals("https://thumb.wikimedia.org/a/Big_tiger.jpg/1920px-Big_tiger.jpg", big.files[1].url)
        assertEquals("Big tiger.jpg", big.files[1].fileName)
        assertEquals(FreeMark.NOT_IN_COPYRIGHT, found.last().freeMark)
        assertEquals(1, found.last().files.size)
    }

    @Test
    fun picturesPhonesCannotOpenComeAsOrdinaryOnesFirst() {
        val (drawing, scan) = CommonsSource.parsePictures(
            commons(picture(1, "Rook.svg", 45, 45, "500px-Rook.svg.png"), picture(2, "Scan.tif", 4000, 2000, "lossy-page1-500px-Scan.tif.jpg"))
        )
        assertEquals(listOf("Rook.png", "Rook.svg"), drawing.files.map { it.fileName })
        assertEquals("1920 × 1920", drawing.files.first().label)
        assertEquals("https://thumb.wikimedia.org/a/Scan.tif/lossy-page1-1920px-Scan.tif.jpg", scan.files.first().url)
        assertEquals("Scan.jpg", scan.files.first().fileName)
    }

    private fun sound(index: Int, name: String, seconds: Double, mime: String = "application/ogg") =
        """{"index": $index, "title": "File:$name", "imageinfo": [{"size": 5000, "duration": $seconds, "mime": "$mime", "url": "https://upload.wikimedia.org/a/$name"}]}"""

    @Test
    fun soundsLeaveOutSpokenWordsAndNotes() {
        val found = CommonsSource.parseSounds(
            commons(
                sound(1, "LL-Q1860 (eng)-Someone-piano.wav", 1.2), sound(2, "En-us-piano.ogg", 1.1), sound(3, "Moonlight Sonata.ogg", 364.8),
                sound(4, "Sonata No. 3.mid", 188.0, "audio/midi"), sound(5, "Meow.ogg", 0.7)
            )
        )
        assertEquals(listOf("Moonlight Sonata", "Meow"), found.map { it.title })
        assertEquals(listOf(364, 1), found.map { it.durationSeconds })
        assertEquals("Moonlight Sonata.ogg", found.first().files.single().fileName)
        assertFalse(CommonsSource.isPronunciation("Bach-Prelude in C", 120.0))
    }

    @Test
    fun commonsSaysInsideItsAnswerThatItIsBusy() {
        assertTrue(CommonsSource.isBusy("""{"error": {"code": "cirrussearch-too-busy-error", "info": "Search is currently too busy."}}"""))
        assertFalse(CommonsSource.isBusy(commons()))
        assertTrue(CommonsSource.parsePictures("""{"batchcomplete": true}""").isEmpty())
    }

    @Test
    fun openversePicturesAreRead() {
        val (tiger, museum) = OpenverseSource.parseSearch(
            """{"results": [
              {"id": "1", "title": "tiger", "creator": "Mathias", "license": "cc0", "url": "https://live.staticflickr.com/1_b.jpg", "width": 1024, "height": 678,
               "thumbnail": "https://api.openverse.org/v1/images/1/thumb/", "foreign_landing_url": "https://www.flickr.com/1", "filesize": null, "filetype": null},
              {"id": "2", "title": null, "license": "by-nc", "url": "https://museum.example/download?id=7"},
              {"id": "3", "title": "No address"}
            ]}"""
        )
        assertEquals("1024 × 678", tiger.files.single().label)
        assertEquals("tiger.jpg", tiger.files.single().fileName)
        assertEquals("https://www.flickr.com/1", tiger.pageUrl)
        assertEquals(FreeMark.NOT_IN_COPYRIGHT, tiger.freeMark)
        assertEquals("Picture.jpg", museum.files.single().fileName)
        assertEquals("JPG", museum.files.single().label)
        assertEquals(FreeMark.FREE_TO_SHARE, museum.freeMark)
    }

    @Test
    fun soundCloudSongsAreRead() {
        val songs = SoundCloudSource.parseSearch(
            """{"entries": [
              {"id": "1", "title": "Sonata", "uploader": "Violins", "duration": 200.5, "webpage_url": "https://soundcloud.com/v/sonata", "license": "cc-by",
               "thumbnails": [{"width": 47, "url": "https://i/47.jpg"}, {"width": 300, "url": "https://i/300.jpg"}, {"url": "https://i/original.jpg"}]},
              {"id": "2", "title": "Other", "webpage_url": "https://soundcloud.com/v/other", "license": "all-rights-reserved"}
            ]}"""
        )
        assertEquals(listOf("https://soundcloud.com/v/sonata", "https://soundcloud.com/v/other"), songs.map { it.pageUrl })
        assertEquals("https://i/300.jpg", songs.first().imageUrl)
        assertEquals(200, songs.first().durationSeconds)
        assertEquals(listOf(FreeMark.FREE_TO_SHARE, null), songs.map { it.freeMark })
    }

    @Test
    fun musicIsLookedForByArtistToo() {
        assertEquals("(title:grateful OR creator:grateful) AND (title:dead OR creator:dead)", ArchiveOrg.titleOrMakerQuery("Grateful Dead"))
        assertEquals("title:(\"\")", ArchiveOrg.titleOrMakerQuery("?!"))
    }

    private val album = result(SearchSourceId.ARCHIVE_MUSIC, "holmes", "Sherlock Holmes")

    @Test
    fun albumsComeInOneZipAndByTrack() {
        val files = ArchiveOrg.parseFiles(
            """{"metadata": {}, "files": [
              {"name": "h_10.mp3", "format": "VBR MP3", "size": "30", "title": "Ten", "track": "10/12"},
              {"name": "h_02.mp3", "format": "VBR MP3", "size": "20", "title": "Two", "track": "2/12"},
              {"name": "h_02.ogg", "format": "Ogg Vorbis", "size": "5", "original": "h_02.mp3"},
              {"name": "h_02_64kb.mp3", "format": "64Kbps MP3", "size": "10", "original": "h_02.mp3"},
              {"name": "cover.jpg", "format": "JPEG", "size": "1"}
            ]}""",
            "holmes", album
        )
        assertEquals(listOf("ZIP", "Two", "Ten"), files.map { it.label })
        assertEquals(2, files.first().tracks)
        assertEquals(50L, files.first().sizeBytes)
        assertEquals("https://archive.org/compress/holmes/formats=VBR%20MP3&file=/holmes.zip", files.first().url)
        assertEquals("Sherlock Holmes.zip", files.first().fileName)
        assertEquals("h_02.mp3", files[1].fileName)
    }

    @Test
    fun oneSongTakesTheNameOfItsPage() {
        val file = ArchiveOrg.parseFiles(
            """{"metadata": {}, "files": [{"name": "a b.flac", "format": "Flac", "size": "90"}, {"name": "a b.mp3", "format": "VBR MP3", "size": "20", "original": "a b.flac"}]}""",
            "holmes", album
        ).single()
        assertEquals("Sherlock Holmes.mp3", file.fileName)
        assertEquals("MP3", file.label)
        assertEquals("https://archive.org/download/holmes/a%20b.mp3", file.url)
    }

    @Test
    fun archiveTorrentsSayWhatIsInThem() {
        val torrent = ArchiveTorrentsSource.parseSearch(
            """{"response": {"docs": [{"identifier": "BigBuckBunny", "title": "Big Buck Bunny", "mediatype": "movies", "item_size": 19600000000, "licenseurl": "http://creativecommons.org/licenses/by/3.0/"}]}}"""
        ).single()
        assertEquals("https://archive.org/download/BigBuckBunny/BigBuckBunny_archive.torrent", torrent.files.single().url)
        assertEquals(SearchCategory.VIDEOS, torrent.contents)
        assertEquals(19_600_000_000L, torrent.sizeBytes)
        // Or the film would be missing from the videos.
        assertTrue(torrent.archiveIds.isEmpty())
    }

    @Test
    fun fossTorrentsAreReadAndSearched() {
        val list = FossTorrentsSource.parse(
            """<rss version="2.0"><channel><title>FOSS Torrents</title>
              <item><title>Linux Mint 22 - Cinnamon (x86_64)</title><link>https://fosstorrents.com/direct-files/mint.iso.torrent</link><pubDate>Wed, 11 Mar 2026 18:44:05 -0300</pubDate></item>
              <item><title>Ubuntu 26.04 (x86_64) (x86_64)</title><link>https://fosstorrents.com/direct-files/ubuntu+1.iso.torrent</link></item>
              <item><title>Rescue - Linux Mint edition</title><link>https://fosstorrents.com/direct-files/rescue.iso.torrent</link></item>
              <item><title>Not a torrent</title><link>https://fosstorrents.com/news</link></item>
            </channel></rss>"""
        )
        assertEquals(listOf(2026, null, null), list.map { it.year })
        assertEquals(listOf("Linux Mint 22 - Cinnamon (x86_64)", "Rescue - Linux Mint edition"), FossTorrentsSource.matching(list.reversed(), "linux mint").map { it.title })
        val ubuntu = FossTorrentsSource.matching(list, "Ubuntu").single()
        assertEquals("Ubuntu 26.04 (x86_64)", ubuntu.title)
        assertEquals("https://fosstorrents.com/files/download.php?file=ubuntu%2B1.iso.torrent", ubuntu.files.single().url)
        assertTrue(ubuntu.files.single().isTorrent)
        assertTrue(FossTorrentsSource.matching(list, "...").isEmpty())
    }

    @Test
    fun papersComeUpNowAndThenBetweenBooks() {
        val books = (1..5).map { result(SearchSourceId.ARCHIVE_BOOKS, "b$it", "Chess part $it", freeMark = FreeMark.FREE_TO_READ) }
        val papers = listOf("Learning chess", "Chess").mapIndexed { i, title -> result(SearchSourceId.ARXIV, "p$i", title, freeMark = FreeMark.FREE_TO_READ) }
        val merged = mergeResults("chess", mapOf(SearchSourceId.ARCHIVE_BOOKS to books, SearchSourceId.ARXIV to papers))
        // The one that is exactly the search is first.
        assertEquals(listOf("p1", "b1", "b2", "b3", "b4", "b5", "p0"), merged.map { it.sourceKey })
    }

    @Test
    fun aProgramComesBeforeTalksAboutIt() {
        val merged = mergeResults(
            "ubuntu",
            mapOf(
                SearchSourceId.ARCHIVE_TORRENTS to listOf(result(SearchSourceId.ARCHIVE_TORRENTS, "talk", "Install Ubuntu on a Mac", freeMark = FreeMark.FREE_TO_SHARE)),
                SearchSourceId.FOSS_TORRENTS to listOf(result(SearchSourceId.FOSS_TORRENTS, "one", "Ubuntu 26.04"), result(SearchSourceId.FOSS_TORRENTS, "two", "Ubuntu Budgie"))
            )
        )
        assertEquals(listOf("one", "two", "talk"), merged.map { it.sourceKey })
    }
}
