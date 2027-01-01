package com.getter.media

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.getter.core.tr

enum class YtdlpChannel(val key: String, private val labelSource: String, private val hintSource: String) {
    STABLE("stable", "Stable", "Tested releases, updated less often"),
    NIGHTLY("nightly", "Nightly", "Daily builds with the newest site fixes (default)"),
    MASTER("master", "Master", "Newest changes as soon as they land, least tested");

    val label: String get() = tr(labelSource)
    val hint: String get() = tr(hintSource)

    companion object {
        fun fromKey(key: String?): YtdlpChannel = entries.firstOrNull { it.key == key } ?: NIGHTLY
    }
}

enum class PreferredQuality(val maxHeight: Int, private val labelSource: String) {
    BEST(0, "Best available"),
    P2160(2160, "Up to 4K"),
    P1440(1440, "Up to 1440p"),
    P1080(1080, "Up to 1080p"),
    P720(720, "Up to 720p"),
    P480(480, "Up to 480p"),
    P360(360, "Up to 360p"),
    AUDIO(-1, "Audio only");

    val label: String get() = tr(labelSource)

    /** The quality itself, such as "1080p". */
    val shortLabel: String get() = if (maxHeight > 0) "${maxHeight}p" else label

    companion object {
        fun fromHeight(h: Int): PreferredQuality = entries.firstOrNull { it.maxHeight == h } ?: BEST
    }
}

enum class AudioOutputFormat(val key: String, private val labelSource: String, private val hintSource: String) {
    ORIGINAL("original", "Original", "M4A or Opus as the site sends it: no conversion, best quality, fastest"),
    M4A("m4a", "M4A", "Almost as good, and also plays on iPhones and in most cars"),
    MP3("mp3", "MP3", "Converted to MP3 (uses FFmpeg), plays everywhere");

    val label: String get() = tr(labelSource)
    val hint: String get() = tr(hintSource)

    companion object {
        fun fromKey(key: String?): AudioOutputFormat = entries.firstOrNull { it.key == key } ?: ORIGINAL
    }
}

object MediaPreferences {
    internal const val FILE = "getter_media_prefs"
    private var prefs: SharedPreferences? = null

    private val _snifferEnabled = MutableStateFlow(true)
    val snifferEnabled: StateFlow<Boolean> = _snifferEnabled.asStateFlow()

    /** A small download button on the videos and players of a page. */
    private val _mediaButtons = MutableStateFlow(true)
    val mediaButtons: StateFlow<Boolean> = _mediaButtons.asStateFlow()

    private val _useYtdlp = MutableStateFlow(true)
    val useYtdlp: StateFlow<Boolean> = _useYtdlp.asStateFlow()

    private val _useBrowserCookies = MutableStateFlow(true)
    val useBrowserCookies: StateFlow<Boolean> = _useBrowserCookies.asStateFlow()

    private val _autoUpdateYtdlp = MutableStateFlow(true)
    val autoUpdateYtdlp: StateFlow<Boolean> = _autoUpdateYtdlp.asStateFlow()

    private val _channel = MutableStateFlow(YtdlpChannel.NIGHTLY)
    val channel: StateFlow<YtdlpChannel> = _channel.asStateFlow()

    private val _preferredQuality = MutableStateFlow(PreferredQuality.BEST)
    val preferredQuality: StateFlow<PreferredQuality> = _preferredQuality.asStateFlow()

    /** Downloads in the preferred quality right away, without showing the list. */
    private val _quickDownload = MutableStateFlow(false)
    val quickDownload: StateFlow<Boolean> = _quickDownload.asStateFlow()

    private val _container = MutableStateFlow("mp4")
    val container: StateFlow<String> = _container.asStateFlow()

    private val _audioFormat = MutableStateFlow(AudioOutputFormat.ORIGINAL)
    val audioFormat: StateFlow<AudioOutputFormat> = _audioFormat.asStateFlow()

    /** Writes title, artist, album and cover into sound files. */
    private val _songDetails = MutableStateFlow(true)
    val songDetails: StateFlow<Boolean> = _songDetails.asStateFlow()

    private val _segmentConnections = MutableStateFlow(8)
    val segmentConnections: StateFlow<Int> = _segmentConnections.asStateFlow()

    private val _preferH264 = MutableStateFlow(true)
    val preferH264: StateFlow<Boolean> = _preferH264.asStateFlow()

    /** The subtitle languages picked last time. */
    var subtitleLanguages: List<String>
        get() = prefs?.getString("subtitle_languages", null).orEmpty().split(',').filter { it.isNotBlank() }
        set(value) { prefs?.edit()?.putString("subtitle_languages", value.joinToString(","))?.apply() }

    /** The languages picked last time for the sound. Empty for the one a video usually has. */
    var soundLanguages: List<String>
        get() = prefs?.getString("sound_languages", null).orEmpty().split(',').filter { it.isNotBlank() }
        set(value) { prefs?.edit()?.putString("sound_languages", value.joinToString(","))?.apply() }

    /** Saves subtitles next to the video instead of inside it. */
    var subtitleFiles: Boolean
        get() = prefs?.getBoolean("subtitle_files", false) ?: false
        set(value) { prefs?.edit()?.putBoolean("subtitle_files", value)?.apply() }

    /** Recordings of live streams stop at this size. 0 for no limit. */
    var recordLimitGb: Int
        get() = prefs?.getInt("record_limit_gb", 5) ?: 5
        set(value) { prefs?.edit()?.putInt("record_limit_gb", value)?.apply() }

    var lastAutoUpdateCheckMs: Long
        get() = prefs?.getLong("last_auto_update_ms", 0L) ?: 0L
        set(value) { prefs?.edit()?.putLong("last_auto_update_ms", value)?.apply() }

    @Synchronized
    fun init(context: Context) {
        DecodedPlaylists.init(context)
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs = p
        _snifferEnabled.value = p.getBoolean("sniffer_enabled", true)
        _mediaButtons.value = p.getBoolean("media_buttons", true)
        _useYtdlp.value = p.getBoolean("use_ytdlp", true)
        _useBrowserCookies.value = p.getBoolean("use_browser_cookies", true)
        _autoUpdateYtdlp.value = p.getBoolean("auto_update_ytdlp", true)
        _channel.value = YtdlpChannel.fromKey(p.getString("ytdlp_channel", null))
        _preferredQuality.value = PreferredQuality.fromHeight(p.getInt("preferred_quality", 0))
        _quickDownload.value = p.getBoolean("quick_download", false)
        _container.value = p.getString("container", "mp4").takeIf { it == "mp4" || it == "mkv" } ?: "mp4"
        _audioFormat.value = AudioOutputFormat.fromKey(p.getString("audio_format", null))
        _songDetails.value = p.getBoolean("song_details", true)
        _segmentConnections.value = p.getInt("segment_connections", 8).coerceIn(1, 16)
        _preferH264.value = p.getBoolean("prefer_h264", true)
    }

    fun setSnifferEnabled(v: Boolean) { _snifferEnabled.value = v; prefs?.edit()?.putBoolean("sniffer_enabled", v)?.apply() }
    fun setMediaButtons(v: Boolean) { _mediaButtons.value = v; prefs?.edit()?.putBoolean("media_buttons", v)?.apply() }
    fun setUseYtdlp(v: Boolean) { _useYtdlp.value = v; prefs?.edit()?.putBoolean("use_ytdlp", v)?.apply() }
    fun setUseBrowserCookies(v: Boolean) { _useBrowserCookies.value = v; prefs?.edit()?.putBoolean("use_browser_cookies", v)?.apply() }
    fun setAutoUpdateYtdlp(v: Boolean) { _autoUpdateYtdlp.value = v; prefs?.edit()?.putBoolean("auto_update_ytdlp", v)?.apply() }
    fun setChannel(v: YtdlpChannel) { _channel.value = v; prefs?.edit()?.putString("ytdlp_channel", v.key)?.apply() }
    fun setPreferredQuality(v: PreferredQuality) { _preferredQuality.value = v; prefs?.edit()?.putInt("preferred_quality", v.maxHeight)?.apply() }
    fun setQuickDownload(v: Boolean) { _quickDownload.value = v; prefs?.edit()?.putBoolean("quick_download", v)?.apply() }
    fun setContainer(v: String) {
        val c = if (v == "mkv") "mkv" else "mp4"
        _container.value = c
        prefs?.edit()?.putString("container", c)?.apply()
    }
    fun setAudioFormat(v: AudioOutputFormat) { _audioFormat.value = v; prefs?.edit()?.putString("audio_format", v.key)?.apply() }
    fun setSongDetails(v: Boolean) { _songDetails.value = v; prefs?.edit()?.putBoolean("song_details", v)?.apply() }
    fun setSegmentConnections(v: Int) {
        val c = v.coerceIn(1, 16)
        _segmentConnections.value = c
        prefs?.edit()?.putInt("segment_connections", c)?.apply()
    }
    fun setPreferH264(v: Boolean) { _preferH264.value = v; prefs?.edit()?.putBoolean("prefer_h264", v)?.apply() }
}
