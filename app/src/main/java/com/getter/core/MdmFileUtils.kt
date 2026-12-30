package com.getter.core

import java.net.URLDecoder
import java.util.Locale

enum class DownloadCategory(
    private val displayNameSource: String,
    val filterChipLabel: String,
    val folderName: String
) {
    VIDEO("Video", "Video", "Video"),
    MUSIC("Music", "Music", "Music"),
    COMPRESSED("Compressed", "Archives", "Compressed"),
    PROGRAMS("Programs", "Programs", "Programs"),
    DOCUMENTS("Documents", "Documents", "Documents"),
    GENERAL("General", "General", "General");

    val displayName: String get() = tr(displayNameSource)

    companion object {
        fun fromName(raw: String?): DownloadCategory {
            if (raw.isNullOrBlank()) return GENERAL
            return entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) ||
                    it.folderName.equals(raw, ignoreCase = true) ||
                    it.filterChipLabel.equals(raw, ignoreCase = true)
            } ?: GENERAL
        }
    }
}

object MdmFileUtils {

    // File-type list adapted from Mister Download Manager, Copyright (c) 2026 Ahmed Nefzaoui,
    // GPL-3.0-or-later. See THIRD_PARTY_NOTICES.md.
    const val MDM_DEFAULT_TYPES_RAW =
        "00* 3DM 3DS 3GP 3MF 7Z AAB AAC ABC ACE AFDESIGN AFPHOTO AI AIF AIFF APE APK APKM APKS " +
        "APPIMAGE APPX APPXBUNDLE ARJ ARROW ARW ASF AU AVI AVRO AZW AZW3 BAK BAM BIN BLEND BZ BZ2 " +
        "C4D CAB CAF CBR CBZ CCD CHD CKPT CPIO CR2 CR3 CRAM CSO DAE DAT DCM DDS DEB DFF DIVX DJVU " +
        "DMG DNG DOC DOCX DSF DWG DXF EPS EPUB EXE EXR F3D F4V FASTA FASTQ FB2 FBX FEATHER FIG FITS " +
        "FLAC FLATPAK FQ GCODE GCZ GEM GGML GGUF GLB GLTF GPKG GRIB GRIB2 GZ GZIP H5 HDF5 HDR IGES " +
        "IGS IMG INDD IPA ISO ISZ JAR JOBLIB JSONL KERAS KRA LAS LAZ LLAMAFILE LWO LZ LZ4 LZH LZMA " +
        "M2T M2TS M2V M4A M4B M4V MA MAT MAX MB MBTILES MDF MDS MID MIDI MKA MKV MLMODEL MOBI MOV " +
        "MP3 MP4 MPA MPE MPEG MPG MSI MSIX MSIXBUNDLE MSP MSU MTS MXF NC NDJSON NEF NEMO NII NPY " +
        "NPZ NRG NSP NSZ NUPKG OBJ ODP ODS ODT OGG OGM OGV ONNX OPUS ORC ORF OTF OVA OVF PAK PARQUET " +
        "PB PBF PDF PICKLE PK3 PK4 PKG PKL PLJ PLY POTX PPS PPSX PPT PPTX PSB PSD PT PTH QCOW QCOW2 " +
        "QT R0* R1* R2* R3* R4* R5* R6* R7* R8* R9* RA RAF RAR RDS RM RMVB RPM RTF RUN RVZ RW2 " +
        "SAFETENSORS SEA SF2 SFZ SHP SIT SITX SKETCH SKP SLDASM SLDPRT SNAP SQLITE SQLITE3 STEP STL " +
        "STP TAR TBZ TBZ2 TFLITE TGA TGZ TIF TIFF TLZ TORRENT TTA TTC TTF TXZ TZST UNITYPACKAGE USD " +
        "USDA USDC USDZ VDB VDI VHD VHDX VMDK VOB VPK VSIX WAV WBFS WEBM WHL WIM WMA WMV WRL WTV WUA " +
        "WV X3D XAPK XCF XCI XLS XLSB XLSM XLSX XZ Z Z0* ZIP ZIPX ZPR ZST ZTL"

    val MDM_EXACT_EXTENSIONS: Set<String> by lazy {
        MDM_DEFAULT_TYPES_RAW
            .split(Regex("\\s+"))
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() && !it.contains('*') }
            .toHashSet()
    }

    private val MDM_WILDCARD_REGEXES: List<Regex> by lazy {
        MDM_DEFAULT_TYPES_RAW
            .split(Regex("\\s+"))
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.contains('*') }
            .map { pattern ->
                val regexBody = pattern.replace("*", "[a-z0-9]+")
                Regex("^$regexBody$", RegexOption.IGNORE_CASE)
            }
    }

    private val COMPOUND_ARCHIVE_SUFFIXES = listOf(
        ".tar.gz", ".tar.bz2", ".tar.xz", ".tar.zst", ".tar.lz", ".tar.lzma"
    )

    private val WEB_PAGE_EXCLUSIONS = setOf(
        "html", "htm", "php", "asp", "aspx", "jsp", "jspx", "shtml", "xhtml", "cfm", "cgi", "js", "css", "json", "xml"
    )

    private val VIDEO_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "f4v", "divx", "qt", "wmv", "asf",
        "mpg", "mpeg", "mpe", "m2v", "mts", "m2ts", "m2t", "3gp", "ogv", "ogm", "rm", "rmvb", "vob", "wtv", "mxf"
    )

    private val MUSIC_EXTENSIONS = setOf(
        "mp3", "m4a", "opus", "flac", "wav", "aac", "ogg", "m4b", "mka", "mpa", "ape",
        "aif", "aiff", "wma", "mid", "midi", "ra", "tta", "wv", "dsf", "dff", "caf", "au"
    )

    private val COMPRESSED_EXTENSIONS = setOf(
        "zip", "rar", "7z", "tar", "gz", "xz", "bz", "bz2", "tgz", "tbz", "tbz2", "txz", "tzst",
        "tar.gz", "tar.bz2", "tar.xz", "tar.zst", "tar.lz", "tar.lzma",
        "zipx", "zst", "lz", "lz4", "lzh", "lzma", "cab", "arj", "ace", "cpio", "z", "sit", "sitx", "iso", "img", "dmg"
    )

    private val PROGRAM_EXTENSIONS = setOf(
        "apk", "xapk", "apks", "apkm", "aab", "exe", "msi", "msix", "msixbundle",
        "appx", "appxbundle", "msp", "msu", "deb", "rpm", "appimage", "flatpak", "snap", "run", "pkg", "ipa", "jar"
    )

    private val DOCUMENT_EXTENSIONS = setOf(
        "pdf", "epub", "doc", "docx", "xlsx", "xls", "xlsb", "xlsm", "ppt", "pptx", "pps", "ppsx", "potx",
        "odt", "ods", "odp", "rtf", "mobi", "azw", "azw3", "djvu", "fb2", "cbr", "cbz"
    )

    fun classifyCategory(fileName: String, url: String = "", mimeType: String? = null): DownloadCategory {
        val lowerName = fileName.trim().lowercase(Locale.ROOT)
        for (compound in COMPOUND_ARCHIVE_SUFFIXES) {
            if (lowerName.endsWith(compound)) {
                return DownloadCategory.COMPRESSED
            }
        }

        val extFromName = lowerName.substringAfterLast('.', "").trim()
        val ext = if (extFromName.isNotEmpty() && extFromName != lowerName) {
            extFromName
        } else {
            extractMatchedMdmExtension(url)?.lowercase(Locale.ROOT).orEmpty()
        }

        if (ext.isNotEmpty()) {
            when {
                ext in VIDEO_EXTENSIONS -> return DownloadCategory.VIDEO
                ext in MUSIC_EXTENSIONS -> return DownloadCategory.MUSIC
                ext in COMPRESSED_EXTENSIONS || MDM_WILDCARD_REGEXES.any { it.matches(ext) } -> return DownloadCategory.COMPRESSED
                ext in PROGRAM_EXTENSIONS -> return DownloadCategory.PROGRAMS
                ext in DOCUMENT_EXTENSIONS -> return DownloadCategory.DOCUMENTS
            }
        }

        val cleanMime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cleanMime.startsWith("video/") -> DownloadCategory.VIDEO
            cleanMime.startsWith("audio/") -> DownloadCategory.MUSIC
            cleanMime.contains("android.package-archive") || cleanMime.contains("msdownload") -> DownloadCategory.PROGRAMS
            cleanMime.contains("zip") || cleanMime.contains("rar") || cleanMime.contains("7z") ||
                cleanMime.contains("tar") || cleanMime.contains("gzip") || cleanMime.contains("xz") -> DownloadCategory.COMPRESSED
            cleanMime.contains("pdf") || cleanMime.contains("epub") || cleanMime.contains("msword") ||
                cleanMime.contains("excel") || cleanMime.contains("powerpoint") || cleanMime.contains("opendocument") -> DownloadCategory.DOCUMENTS
            else -> DownloadCategory.GENERAL
        }
    }

    fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null

        val utf8Regex = Regex("""\bfilename\*\s*=\s*(?:UTF-8'[^']*'|utf-8'[^']*')?([^;]+)""", RegexOption.IGNORE_CASE)
        utf8Regex.find(header)?.groupValues?.getOrNull(1)?.let { encoded ->
            val decoded = runCatching { URLDecoder.decode(encoded.trim().trim('"', '\'').replace("+", "%2B"), "UTF-8") }
                .getOrNull()
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.trim()
            if (!decoded.isNullOrBlank()) return decoded
        }

        val quotedRegex = Regex("""\bfilename\s*=\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
        quotedRegex.find(header)?.groupValues?.getOrNull(1)?.let { raw ->
            val cleaned = raw.substringAfterLast('/').substringAfterLast('\\').trim()
            if (cleaned.isNotBlank()) return cleaned
        }

        val bareRegex = Regex("""\bfilename\s*=\s*([^;\s]+)""", RegexOption.IGNORE_CASE)
        bareRegex.find(header)?.groupValues?.getOrNull(1)?.let { raw ->
            val cleaned = raw.trim('"', '\'').substringAfterLast('/').substringAfterLast('\\').trim()
            if (cleaned.isNotBlank()) return cleaned
        }

        return null
    }

    fun extractMatchedMdmExtension(url: String): String? {
        val raw = url.trim()
        if (raw.isEmpty() || raw.startsWith("blob:") || raw.startsWith("data:") || raw.startsWith("about:")) {
            return null
        }

        val cleanPath = raw.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#')
        for (compound in COMPOUND_ARCHIVE_SUFFIXES) {
            if (cleanPath.endsWith(compound)) {
                return compound.removePrefix(".")
            }
        }

        val lastSegment = cleanPath.substringAfterLast('/')
        val dotIndex = lastSegment.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == lastSegment.length - 1) return null

        val ext = lastSegment.substring(dotIndex + 1)
        if (ext in WEB_PAGE_EXCLUSIONS) return null

        if (MDM_EXACT_EXTENSIONS.contains(ext)) {
            return ext
        }
        if (MDM_WILDCARD_REGEXES.any { it.matches(ext) }) {
            return ext
        }
        return null
    }

    fun isDirectDownloadableUrl(url: String): Boolean {
        return !isFilePageUrl(url) && extractMatchedMdmExtension(url) != null
    }

    private val WIKI_FILE_PAGE = Regex("""^/wiki/[^/:.]+(:|%3a).+""", RegexOption.IGNORE_CASE)
    private val REPO_FILE_PAGE = Regex("""^/[^/]+/[^/]+/(blob|blame|commits|edit)/.+""", RegexOption.IGNORE_CASE)

    /**
     * True for web pages about a file whose address ends like the file itself, such as
     * commons.wikimedia.org/wiki/File:Film.webm or github.com/user/repo/blob/main/app.apk.
     */
    fun isFilePageUrl(url: String): Boolean {
        val raw = url.trim()
        val schemeEnd = raw.indexOf("://")
        if (!raw.startsWith("http", ignoreCase = true) || schemeEnd < 0) return false
        val address = raw.substring(schemeEnd + 3).substringBefore('?').substringBefore('#')
        val host = address.substringBefore('/').substringBefore(':').lowercase(Locale.ROOT)
        val path = address.substringAfter('/', "").let { if (it.isEmpty()) return false else "/$it" }

        // MediaWiki pages: "File:Film.webm", also in other languages ("Datei:", "Fichier:").
        if (WIKI_FILE_PAGE.matches(path)) return true
        // Code hosting: the page that shows a file, not the file.
        if ((host == "github.com" || host == "www.github.com") && REPO_FILE_PAGE.matches(path)) return true
        return path.contains("/-/blob/", ignoreCase = true)
    }

    fun extractCandidateHttpUrlFromText(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        val match = urlRegex.find(rawText.trim())?.value ?: return null
        return if (isDirectDownloadableUrl(match)) match else null
    }

    fun extractAllHttpUrlsFromText(rawText: String?): List<String> {
        if (rawText.isNullOrBlank()) return emptyList()
        val urlRegex = Regex("""https?://[^\s"'<>\]\)]+""", RegexOption.IGNORE_CASE)
        val seen = LinkedHashSet<String>()
        for (match in urlRegex.findAll(rawText)) {
            val cleaned = match.value.trimEnd('.', ',', ';', ')', ']', '"', '\'')
            if (cleaned.startsWith("http://", ignoreCase = true) ||
                cleaned.startsWith("https://", ignoreCase = true)
            ) {
                seen.add(cleaned)
            }
        }
        return seen.toList()
    }

    fun formatSpeedLimitKbps(kbps: Int): String {
        if (kbps <= 0) return tr("Unlimited")
        return if (kbps >= 1024) {
            val mbps = kbps / 1024.0
            if (mbps % 1.0 == 0.0) {
                "${mbps.toInt()} MB/s"
            } else {
                String.format(Locale.US, "%.1f MB/s", mbps)
            }
        } else {
            "$kbps KB/s"
        }
    }

    fun guessMimeTypeFromUrl(url: String): String {
        val ext = extractMatchedMdmExtension(url)?.lowercase(Locale.ROOT)
            ?: url.lowercase(Locale.ROOT).substringBefore('?').substringBefore('#').substringAfterLast('.', "")
        return guessMimeTypeFromExtension(ext)
    }

    fun guessMimeTypeFromExtension(ext: String): String {
        return when (ext.lowercase(Locale.ROOT).removePrefix(".")) {
            "mp4", "m4v", "f4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi", "divx" -> "video/x-msvideo"
            "mov", "qt" -> "video/quicktime"
            "wmv", "asf" -> "video/x-ms-wmv"
            "mpg", "mpeg", "mpe", "m2v", "mpv" -> "video/mpeg"
            "ts", "mts", "m2t", "m2ts" -> "video/mp2t"
            "3gp" -> "video/3gpp"
            "ogv", "ogm" -> "video/ogg"
            "m3u8" -> "application/x-mpegURL"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "mpd" -> "application/dash+xml"
            "mp3", "mpa" -> "audio/mpeg"
            "m4a", "m4b", "aac" -> "audio/mp4"
            "flac" -> "audio/flac"
            "wav" -> "audio/x-wav"
            "ogg", "opus" -> "audio/ogg"
            "ape" -> "audio/x-ape"
            "aif", "aiff" -> "audio/x-aiff"
            "wma" -> "audio/x-ms-wma"
            "mid", "midi" -> "audio/midi"
            "apk", "apks", "apkm", "xapk" -> "application/vnd.android.package-archive"
            "aab" -> "application/x-authorware-bin"
            "zip", "zipx", "cbz", "jar", "whl", "nupkg", "vsix" -> "application/zip"
            "rar", "cbr" -> "application/vnd.rar"
            "7z", "cb7" -> "application/x-7z-compressed"
            "tar", "tgz", "tbz", "tbz2", "txz", "tzst", "tar.gz", "tar.bz2", "tar.xz", "tar.zst" -> "application/x-tar"
            "gz", "gzip" -> "application/gzip"
            "bz", "bz2" -> "application/x-bzip2"
            "xz" -> "application/x-xz"
            "zst" -> "application/zstd"
            "iso", "img", "udf", "nrg", "mds", "mdf", "ccd", "cso", "rvz", "wbfs" -> "application/x-iso9660-image"
            "dmg" -> "application/x-apple-diskimage"
            "exe", "msi", "msix", "msixbundle", "appx", "appxbundle", "msp", "msu" -> "application/x-msdownload"
            "deb" -> "application/vnd.debian.binary-package"
            "rpm" -> "application/x-rpm"
            "pdf" -> "application/pdf"
            "epub" -> "application/epub+zip"
            "mobi", "azw", "azw3" -> "application/x-mobipocket-ebook"
            "djvu" -> "image/vnd.djvu"
            "doc", "docx" -> "application/msword"
            "xls", "xlsx", "xlsb", "xlsm" -> "application/vnd.ms-excel"
            "ppt", "pptx", "pps", "ppsx", "potx" -> "application/vnd.ms-powerpoint"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "rtf" -> "application/rtf"
            "torrent" -> "application/x-bittorrent"
            "ttf", "ttc" -> "font/ttf"
            "otf" -> "font/otf"
            "psd", "psb" -> "image/vnd.adobe.photoshop"
            "tif", "tiff" -> "image/tiff"
            "hdr", "exr" -> "image/x-hdr"
            "glb" -> "model/gltf-binary"
            "gltf" -> "model/gltf+json"
            "stl" -> "model/stl"
            "obj" -> "model/obj"
            "sqlite", "sqlite3" -> "application/vnd.sqlite3"
            else -> "application/octet-stream"
        }
    }

    fun formatByteCount(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (unitIndex == 0) {
            "$bytes B"
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun formatDuration(seconds: Long): String {
        if (seconds < 0L) return ""
        if (seconds < 60L) return "${seconds}s"
        val hrs = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hrs > 0L -> "${hrs}h ${mins}m"
            else -> "${mins}m ${secs}s"
        }
    }

    fun detectCdnFromHeaders(headers: Map<String?, List<String>>, finalUrl: String = ""): String? {
        val normalized = headers.entries.associate { (k, v) ->
            (k?.lowercase(Locale.ROOT) ?: "") to v.joinToString(", ")
        }
        val server = normalized["server"].orEmpty().lowercase(Locale.ROOT)
        val via = normalized["via"].orEmpty().lowercase(Locale.ROOT)
        val xCache = normalized["x-cache"].orEmpty().lowercase(Locale.ROOT)
        val xServedBy = normalized["x-served-by"].orEmpty().lowercase(Locale.ROOT)
        val urlLower = finalUrl.lowercase(Locale.ROOT)

        return when {
            normalized.containsKey("cf-ray") || normalized.containsKey("cf-cache-status") || server.contains("cloudflare") -> "Cloudflare"
            normalized.containsKey("x-amz-cf-id") || normalized.containsKey("x-amz-cf-pop") || via.contains("cloudfront") || urlLower.contains("cloudfront.net") -> "CloudFront"
            normalized.containsKey("x-akamai-transformed") || server.contains("akamai") || server.contains("ghost") || urlLower.contains("akamai") -> "Akamai"
            normalized.containsKey("x-fastly-request-id") || normalized.containsKey("fastly-restarts") || xServedBy.contains("cache-") || via.contains("varnish") -> "Fastly"
            normalized.containsKey("x-goog-generation") || server.contains("gws") || server.contains("uploadserver") || urlLower.contains("googleusercontent") -> "Google CDN"
            server.contains("bunnycdn") || normalized.containsKey("cdn-pullzone") -> "BunnyCDN"
            normalized.containsKey("x-azure-ref") || normalized.containsKey("x-ms-request-id") -> "Azure CDN"
            server.contains("amazons3") || normalized.containsKey("x-amz-request-id") -> "Amazon S3"
            server.contains("github") || urlLower.contains("githubusercontent.com") -> "GitHub CDN"
            xCache.contains("hit") -> "Edge Cache"
            else -> null
        }
    }

    // HttpURLConnection puts the status line under a null key.
    fun formatResponseHeaders(headers: Map<String?, List<String>>): Pair<String?, String> {
        var statusLine: String? = null
        val lines = mutableListOf<String>()
        for ((key, values) in headers) {
            if (key == null) {
                val raw = values.firstOrNull()?.trim()
                if (!raw.isNullOrBlank()) statusLine = raw
            } else {
                for (value in values) {
                    lines.add("$key: $value")
                }
            }
        }
        return statusLine to lines.joinToString("\n")
    }
}
