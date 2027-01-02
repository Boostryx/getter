package com.getter.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import com.getter.ui.theme.AppFontFamily
import com.getter.ui.theme.TransferCardSize
import com.getter.ui.theme.AppThemeStyle
import com.getter.ui.theme.ThemeChoice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.atomic.AtomicLong

enum class DeleteActionPreference {
    ASK_ALWAYS,
    REMOVE_FROM_LIST_ONLY,
    DELETE_WITH_FILE;

    companion object {
        fun fromName(raw: String?): DeleteActionPreference {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: ASK_ALWAYS
        }
    }
}

enum class DnsProvider(
    private val displayNameSource: String,
    val dohEndpoint: String?,
    val bootstrapIp: String?,
    private val subtitleSource: String
) {
    SYSTEM("System Default", null, null, "Use device network DNS"),
    CLOUDFLARE("Cloudflare", "https://cloudflare-dns.com/dns-query", "1.1.1.1", "1.1.1.1 fast private DoH"),
    GOOGLE("Google DNS", "https://dns.google/dns-query", "8.8.8.8", "8.8.8.8 global DoH"),
    ADGUARD("AdGuard DNS", "https://dns.adguard-dns.com/dns-query", "94.140.14.14", "Blocks ads & trackers"),
    QUAD9("Quad9", "https://dns.quad9.net/dns-query", "9.9.9.9", "9.9.9.9 threat protection");

    val displayName: String get() = tr(displayNameSource)
    val subtitle: String get() = tr(subtitleSource)

    companion object {
        fun fromName(raw: String?): DnsProvider {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SYSTEM
        }
    }
}

enum class ProxyType(private val displayNameSource: String) {
    DIRECT("Direct"),
    HTTP("HTTP / HTTPS"),
    SOCKS5("SOCKS5");

    val displayName: String get() = tr(displayNameSource)

    companion object {
        fun fromName(raw: String?): ProxyType {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: DIRECT
        }
    }
}

enum class BrowserSearchEngine(
    val displayName: String,
    val searchUrlPrefix: String
) {
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    BRAVE("Brave Search", "https://search.brave.com/search?q="),
    BING("Bing", "https://www.bing.com/search?q=");

    companion object {
        fun fromName(raw: String?): BrowserSearchEngine {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GOOGLE
        }
    }
}

// How hard the browser refuses popups and invisible click traps.
// NORMAL blocks ad popups and hijacked taps but lets real links, sign-in and download popups
// through (and can offer "Allow once"); STRICT is the older, more aggressive blocker.
enum class PopupBlockMode {
    OFF,
    NORMAL,
    STRICT;

    companion object {
        fun fromName(raw: String?): PopupBlockMode? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

enum class TorrentEncryptionMode(private val displayNameSource: String, private val subtitleSource: String) {
    PREFERRED("Preferred", "Encrypt when supported, fallback allowed"),
    FORCED("Forced", "Require encrypted peer connections only"),
    DISABLED("Disabled", "Plain BitTorrent protocol");

    val displayName: String get() = tr(displayNameSource)
    val subtitle: String get() = tr(subtitleSource)

    companion object {
        fun fromName(raw: String?): TorrentEncryptionMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PREFERRED
        }
    }
}

object UserPreferencesManager {
    internal const val PREFS_NAME = "getter_user_prefs"
    internal const val KEY_DELETE_ACTION = "pref_delete_action_v1"
    internal const val KEY_CLIPBOARD_GRABBER_ENABLED = "pref_clipboard_grabber_v1"
    internal const val KEY_LAST_IGNORED_CLIPBOARD_URL = "pref_last_ignored_clipboard_url_v1"
    internal const val KEY_THEME_STYLE = "pref_theme_style_v2"
    internal const val KEY_APP_ICON_MATCHES_THEME = "pref_app_icon_matches_theme"
    internal const val KEY_FONT_FAMILY = "pref_font_family_v2"
    internal const val KEY_TRANSFER_CARD_SIZE = "pref_transfer_card_size_v1"
    internal const val KEY_CUSTOM_THEME_PRIMARY_HEX = "pref_custom_theme_primary_hex_v1"
    internal const val KEY_CUSTOM_THEME_IS_DARK = "pref_custom_theme_is_dark_v1"
    internal const val KEY_THEME_FOLLOWS_PHONE = "pref_theme_follows_phone"
    internal const val KEY_THEME_LIGHT = "pref_theme_light"
    internal const val KEY_THEME_DARK = "pref_theme_dark"
    internal const val KEY_MAX_THREADS = "pref_max_threads_v2"
    internal const val KEY_MAX_CONCURRENT_TASKS = "pref_max_concurrent_tasks_v2"
    internal const val KEY_WIFI_ONLY = "pref_wifi_only_v2"
    internal const val KEY_DOWNLOAD_DIR = "pref_download_dir_v2"
    internal const val KEY_DOWNLOAD_DIR_TREE_URI = "pref_download_dir_tree_uri_v11"
    internal const val KEY_CATEGORY_FOLDERS = "pref_category_folders"
    internal const val KEY_SHOW_FILE_PREVIEWS = "pref_show_file_previews_v11"
    internal const val KEY_NERD_MODE = "pref_nerd_mode_v3"

    internal const val KEY_GLOBAL_SPEED_LIMIT_KBPS = "pref_global_speed_limit_kbps_v4"
    internal const val KEY_THROTTLE_ONLY_METERED = "pref_throttle_only_metered_v4"
    internal const val KEY_SCHEDULER_ENABLED = "pref_scheduler_enabled_v4"
    internal const val KEY_SCHEDULER_START_MIN = "pref_scheduler_start_min_v4"
    internal const val KEY_SCHEDULER_END_MIN = "pref_scheduler_end_min_v4"
    internal const val KEY_DNS_PROVIDER = "pref_dns_provider_v4"
    internal const val KEY_PROXY_TYPE = "pref_proxy_type_v4"
    internal const val KEY_PROXY_HOST = "pref_proxy_host_v4"
    internal const val KEY_PROXY_PORT = "pref_proxy_port_v4"
    internal const val KEY_PROXY_USERNAME = "pref_proxy_username_v4"
    internal const val KEY_PROXY_PASSWORD = "pref_proxy_password_v4"
    internal const val KEY_REAL_DEBRID_KEY = "pref_real_debrid_key_v4"
    internal const val KEY_ALL_DEBRID_KEY = "pref_all_debrid_key_v4"

    internal const val KEY_BROWSER_SHIELD_ENABLED = "pref_browser_shield_enabled_v5"
    internal const val KEY_BROWSER_BLOCK_SCRIPT_POPUPS = "pref_browser_block_script_popups_v5"
    internal const val KEY_BROWSER_POPUP_BLOCK_MODE = "pref_browser_popup_block_mode_v1"
    internal const val KEY_BROWSER_ALLOW_ONCE_PROMPT = "pref_browser_allow_once_prompt_v1"
    internal const val KEY_BROWSER_WHITELISTED_HOSTS = "pref_browser_whitelisted_hosts_v5"
    internal const val KEY_BROWSER_TRUSTED_POPUP_HOSTS = "pref_browser_trusted_popup_hosts_v7"
    internal const val KEY_BROWSER_LITE_HOSTS = "pref_browser_lite_hosts_v1"
    internal const val KEY_BROWSER_GENTLE_HOSTS = "pref_browser_gentle_hosts_v1"
    internal const val KEY_BROWSER_SEARCH_ENGINE = "pref_browser_search_engine_v6"
    internal const val KEY_BROWSER_FORCE_DARK = "pref_browser_force_dark_v6"
    internal const val KEY_BROWSER_KEEP_HISTORY = "pref_browser_keep_history_v1"
    internal const val KEY_BROWSER_SEARCH_SUGGESTIONS = "pref_browser_search_suggestions_v1"
    internal const val KEY_BROWSER_TEXT_ZOOM = "pref_browser_text_zoom_v1"
    internal const val KEY_ADBLOCK_LISTS = "pref_adblock_lists"

    internal const val KEY_PAUSE_ON_METERED_DATA = "pref_pause_on_metered_data_v10"
    internal const val KEY_DAILY_CELLULAR_CAP_MB = "pref_daily_cellular_cap_mb_v10"
    internal const val KEY_PER_TASK_CELLULAR_CAP_MB = "pref_per_task_cellular_cap_mb_v10"
    internal const val KEY_DAILY_CELLULAR_USED_BYTES = "pref_daily_cellular_used_bytes_v10"
    internal const val KEY_DAILY_CELLULAR_DATE_KEY = "pref_daily_cellular_date_key_v10"
    internal const val KEY_FREE_NIGHT_DATA_ENABLED = "pref_free_night_data_enabled_v10"
    internal const val KEY_FREE_NIGHT_START_MIN = "pref_free_night_start_min_v10"
    internal const val KEY_FREE_NIGHT_END_MIN = "pref_free_night_end_min_v10"
    internal const val KEY_AUTO_RESUME_ON_RECONNECT = "pref_auto_resume_on_reconnect_v10"
    internal const val KEY_AUTO_REFRESH_EXPIRED_LINKS = "pref_auto_refresh_expired_links_v10"
    internal const val KEY_BATTERY_PROMPT_DISMISSED = "pref_battery_prompt_dismissed_v10"
    internal const val KEY_SHOW_SUPPORT_CARD = "pref_show_support_card_v1"
    internal const val KEY_SUPPORT_ASKED = "pref_support_asked_v1"
    internal const val KEY_BATTERY_SAVER_ENABLED = "pref_battery_saver_mode_v1"
    internal const val KEY_SMART_DUPLICATE_DETECTION = "pref_smart_duplicate_detection_v1"
    internal const val KEY_PREALLOCATE_DISK_SPACE = "pref_preallocate_disk_space_v1"
    internal const val KEY_NATIVE_SAFETY_SCAN_ENABLED = "pref_native_safety_scan_enabled_v1"
    internal const val KEY_BANDWIDTH_PRIORITY_MODE = "pref_bandwidth_priority_mode_v1"
    // Old "I've allowed it" overrides. They hid the real battery and data state, so they are no longer read;
    // init() deletes any value left from older versions.
    internal const val KEY_BATTERY_UNRESTRICTED_CONFIRMED = "pref_battery_unrestricted_confirmed_v1"
    internal const val KEY_DATA_UNRESTRICTED_CONFIRMED = "pref_data_unrestricted_confirmed_v1"
    internal const val KEY_RESUME_INTERRUPTED_TRANSFERS = "pref_resume_interrupted_transfers_v1"
    internal const val KEY_OEM_BACKGROUND_ACK = "pref_oem_background_ack_v1"

    internal const val KEY_TORRENT_MAX_DL_KBPS = "pref_torrent_max_dl_kbps_v1"
    internal const val KEY_TORRENT_MAX_UL_KBPS = "pref_torrent_max_ul_kbps_v1"
    internal const val KEY_TORRENT_STOP_AT_RATIO_ONE = "pref_torrent_stop_at_ratio_one_v1"
    internal const val KEY_TORRENT_STOP_SEED_ON_MOBILE = "pref_torrent_stop_seed_mobile_v1"
    internal const val KEY_TORRENT_ENABLE_DHT = "pref_torrent_enable_dht_v1"
    internal const val KEY_TORRENT_ENABLE_PEX = "pref_torrent_enable_pex_v1"
    internal const val KEY_TORRENT_ENABLE_LSD = "pref_torrent_enable_lsd_v1"
    internal const val KEY_TORRENT_PEER_COUNTRIES = "pref_torrent_peer_countries_v1"
    internal const val KEY_TORRENT_ENCRYPTION_MODE = "pref_torrent_encryption_mode_v1"
    internal const val KEY_TORRENT_DEFAULT_SEQUENTIAL = "pref_torrent_default_sequential_v1"
    internal const val KEY_TORRENT_AUTO_EXPORT_PUBLIC = "pref_torrent_auto_export_public_v2"
    internal const val KEY_TORRENT_AUTO_INJECT_TRACKERS = "pref_torrent_auto_inject_trackers_v2"
    internal const val KEY_TORRENT_PUBLIC_TRACKERS_LIST = "pref_torrent_public_trackers_list_v2"
    internal const val KEY_TORRENT_TRACKERS_UPDATED_AT = "pref_torrent_trackers_updated_at_v2"
    internal const val KEY_TORRENT_SORT_OPTION = "pref_torrent_sort_option_v2"
    internal const val KEY_TORRENT_SORT_ASCENDING = "pref_torrent_sort_ascending_v2"
    internal const val KEY_TORRENT_VLC_TIP_DISMISSED = "pref_torrent_vlc_tip_dismissed_v1"

    internal const val KEY_AUTO_CHECK_APP_UPDATES = "pref_auto_check_app_updates_v1"
    internal const val KEY_LAST_APP_UPDATE_CHECK_MS = "pref_last_app_update_check_ms_v1"
    internal const val KEY_SKIPPED_UPDATE_VERSION_CODE = "pref_skipped_update_version_code_v1"

    internal const val KEY_BACKGROUND_ONBOARDING_SHOWN = "pref_background_onboarding_shown_v1"

    val DEFAULT_PUBLIC_TRACKERS: List<String> = listOf(
        "udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce",
        "udp://tracker.torrent.eu.org:451/announce",
        "udp://exodus.desync.com:6969/announce",
        "udp://tracker.openbittorrent.com:6969/announce",
        "udp://open.demonii.com:1337/announce",
        "udp://explodie.org:6969/announce",
        "udp://tracker.dler.org:6969/announce",
        "udp://opentracker.io:6969/announce",
        "https://tracker.tamersunion.org:443/announce"
    )

    val DEFAULT_TRUSTED_CLOUD_HOSTS: Set<String> = setOf(
        "drive.google.com",
        "docs.google.com",
        "drive.usercontent.google.com",
        "googleusercontent.com",
        "accounts.google.com",
        "dropbox.com",
        "dl.dropboxusercontent.com",
        "mediafire.com",
        "mega.nz",
        "mega.io",
        "onedrive.live.com",
        "1drv.ms",
        "sharepoint.com",
        "github.com",
        "githubusercontent.com",
        "objects.githubusercontent.com",
        "gitlab.com",
        "sourceforge.net",
        "pixeldrain.com",
        "gofile.io",
        "krakenfiles.com",
        "buzzheavier.com",
        "terabox.com",
        "1024terabox.com",
        "archive.org",
        "box.com",
        "pcloud.com",
        "icedrive.net",
        "workupload.com",
        "qiwi.gg"
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    private val hostSetsLock = Any()

    private val _deleteActionPreference = MutableStateFlow(DeleteActionPreference.ASK_ALWAYS)
    val deleteActionPreference: StateFlow<DeleteActionPreference> = _deleteActionPreference.asStateFlow()

    private val _clipboardGrabberEnabled = MutableStateFlow(true)
    val clipboardGrabberEnabled: StateFlow<Boolean> = _clipboardGrabberEnabled.asStateFlow()

    private val _themeChoice = MutableStateFlow(ThemeChoice())
    val themeChoice: StateFlow<ThemeChoice> = _themeChoice.asStateFlow()

    private val _fontFamily = MutableStateFlow(AppFontFamily.DEFAULT)
    val fontFamily: StateFlow<AppFontFamily> = _fontFamily.asStateFlow()

    private val _transferCardSize = MutableStateFlow(TransferCardSize.MEDIUM)
    val transferCardSize: StateFlow<TransferCardSize> = _transferCardSize.asStateFlow()

    private val _appIconMatchesTheme = MutableStateFlow(false)
    val appIconMatchesTheme: StateFlow<Boolean> = _appIconMatchesTheme.asStateFlow()

    private val _customThemePrimaryHex = MutableStateFlow("#AB47BC")
    val customThemePrimaryHex: StateFlow<String> = _customThemePrimaryHex.asStateFlow()

    private val _showFilePreviews = MutableStateFlow(true)
    val showFilePreviews: StateFlow<Boolean> = _showFilePreviews.asStateFlow()

    private val _maxThreadsPerTask = MutableStateFlow(16)
    val maxThreadsPerTask: StateFlow<Int> = _maxThreadsPerTask.asStateFlow()

    private val _maxConcurrentDownloads = MutableStateFlow(3)
    val maxConcurrentDownloads: StateFlow<Int> = _maxConcurrentDownloads.asStateFlow()

    private val _wifiOnlyDownloads = MutableStateFlow(false)
    val wifiOnlyDownloads: StateFlow<Boolean> = _wifiOnlyDownloads.asStateFlow()

    private val _downloadDirectory = MutableStateFlow(defaultDownloadDirPath())
    val downloadDirectory: StateFlow<String> = _downloadDirectory.asStateFlow()

    private val _downloadDirectoryTreeUri = MutableStateFlow<String?>(null)
    val downloadDirectoryTreeUri: StateFlow<String?> = _downloadDirectoryTreeUri.asStateFlow()

    /** Folders the user picked for single file types. The other types use their folder in the save folder. */
    private val _categoryFolders = MutableStateFlow<Map<DownloadCategory, SaveFolder>>(emptyMap())
    val categoryFolders: StateFlow<Map<DownloadCategory, SaveFolder>> = _categoryFolders.asStateFlow()

    private val _nerdModeEnabled = MutableStateFlow(false)
    val nerdModeEnabled: StateFlow<Boolean> = _nerdModeEnabled.asStateFlow()

    private val _globalSpeedLimitKbps = MutableStateFlow(0)
    val globalSpeedLimitKbps: StateFlow<Int> = _globalSpeedLimitKbps.asStateFlow()

    private val _throttleOnlyOnMetered = MutableStateFlow(false)
    val throttleOnlyOnMetered: StateFlow<Boolean> = _throttleOnlyOnMetered.asStateFlow()

    private val _schedulerEnabled = MutableStateFlow(false)
    val schedulerEnabled: StateFlow<Boolean> = _schedulerEnabled.asStateFlow()

    private val _schedulerStartMinute = MutableStateFlow(120)
    val schedulerStartMinute: StateFlow<Int> = _schedulerStartMinute.asStateFlow()

    private val _schedulerEndMinute = MutableStateFlow(360)
    val schedulerEndMinute: StateFlow<Int> = _schedulerEndMinute.asStateFlow()

    private val _dnsProvider = MutableStateFlow(DnsProvider.SYSTEM)
    val dnsProvider: StateFlow<DnsProvider> = _dnsProvider.asStateFlow()

    private val _proxyType = MutableStateFlow(ProxyType.DIRECT)
    val proxyType: StateFlow<ProxyType> = _proxyType.asStateFlow()

    private val _proxyHost = MutableStateFlow("")
    val proxyHost: StateFlow<String> = _proxyHost.asStateFlow()

    private val _proxyPort = MutableStateFlow(8080)
    val proxyPort: StateFlow<Int> = _proxyPort.asStateFlow()

    private val _proxyUsername = MutableStateFlow("")
    val proxyUsername: StateFlow<String> = _proxyUsername.asStateFlow()

    private val _proxyPassword = MutableStateFlow("")
    val proxyPassword: StateFlow<String> = _proxyPassword.asStateFlow()

    private val _realDebridApiKey = MutableStateFlow("")
    val realDebridApiKey: StateFlow<String> = _realDebridApiKey.asStateFlow()

    private val _allDebridApiKey = MutableStateFlow("")
    val allDebridApiKey: StateFlow<String> = _allDebridApiKey.asStateFlow()

    private val _browserShieldEnabled = MutableStateFlow(true)
    val browserShieldEnabled: StateFlow<Boolean> = _browserShieldEnabled.asStateFlow()

    private val _browserBlockScriptPopups = MutableStateFlow(true)
    val browserBlockScriptPopups: StateFlow<Boolean> = _browserBlockScriptPopups.asStateFlow()

    private val _browserPopupBlockMode = MutableStateFlow(PopupBlockMode.NORMAL)
    val browserPopupBlockMode: StateFlow<PopupBlockMode> = _browserPopupBlockMode.asStateFlow()

    private val _browserAllowOncePrompt = MutableStateFlow(true)
    val browserAllowOncePrompt: StateFlow<Boolean> = _browserAllowOncePrompt.asStateFlow()

    private val _browserWhitelistedHosts = MutableStateFlow<Set<String>>(emptySet())
    val browserWhitelistedHosts: StateFlow<Set<String>> = _browserWhitelistedHosts.asStateFlow()

    private val _browserLiteHosts = MutableStateFlow<Set<String>>(emptySet())
    val browserLiteHosts: StateFlow<Set<String>> = _browserLiteHosts.asStateFlow()

    private val _browserGentleHosts = MutableStateFlow<Set<String>>(emptySet())
    val browserGentleHosts: StateFlow<Set<String>> = _browserGentleHosts.asStateFlow()

    private val _browserTrustedPopupHosts = MutableStateFlow<Set<String>>(emptySet())
    val browserTrustedPopupHosts: StateFlow<Set<String>> = _browserTrustedPopupHosts.asStateFlow()

    private val _browserSearchEngine = MutableStateFlow(BrowserSearchEngine.GOOGLE)
    val browserSearchEngine: StateFlow<BrowserSearchEngine> = _browserSearchEngine.asStateFlow()

    private val _browserForceDarkWeb = MutableStateFlow(false)
    val browserForceDarkWeb: StateFlow<Boolean> = _browserForceDarkWeb.asStateFlow()

    // Live suggestions from the search engine while typing in the address bar (never in Incognito).
    private val _browserKeepHistory = MutableStateFlow(true)
    val browserKeepHistory: StateFlow<Boolean> = _browserKeepHistory.asStateFlow()

    private val _browserSearchSuggestions = MutableStateFlow(true)
    val browserSearchSuggestions: StateFlow<Boolean> = _browserSearchSuggestions.asStateFlow()

    // Text size for web pages, in percent (WebSettings.textZoom).
    private val _browserTextZoom = MutableStateFlow(100)
    val browserTextZoom: StateFlow<Int> = _browserTextZoom.asStateFlow()

    /** Which filter lists are on, written and read by FilterLists. */
    private val _adblockLists = MutableStateFlow("")
    val adblockLists: StateFlow<String> = _adblockLists.asStateFlow()

    private val _pauseOnMeteredData = MutableStateFlow(false)
    val pauseOnMeteredData: StateFlow<Boolean> = _pauseOnMeteredData.asStateFlow()

    private val _dailyCellularCapMb = MutableStateFlow(0)
    val dailyCellularCapMb: StateFlow<Int> = _dailyCellularCapMb.asStateFlow()

    private val _perTaskCellularCapMb = MutableStateFlow(0)
    val perTaskCellularCapMb: StateFlow<Int> = _perTaskCellularCapMb.asStateFlow()

    private val _dailyCellularUsedBytes = MutableStateFlow(0L)
    val dailyCellularUsedBytes: StateFlow<Long> = _dailyCellularUsedBytes.asStateFlow()

    private val _freeNightDataEnabled = MutableStateFlow(false)
    val freeNightDataEnabled: StateFlow<Boolean> = _freeNightDataEnabled.asStateFlow()

    private val _freeNightStartMinute = MutableStateFlow(0)
    val freeNightStartMinute: StateFlow<Int> = _freeNightStartMinute.asStateFlow()

    private val _freeNightEndMinute = MutableStateFlow(360)
    val freeNightEndMinute: StateFlow<Int> = _freeNightEndMinute.asStateFlow()

    private val _autoResumeOnReconnect = MutableStateFlow(true)
    val autoResumeOnReconnect: StateFlow<Boolean> = _autoResumeOnReconnect.asStateFlow()

    private val _autoRefreshExpiredLinks = MutableStateFlow(true)
    val autoRefreshExpiredLinks: StateFlow<Boolean> = _autoRefreshExpiredLinks.asStateFlow()

    /** The card about supporting Getter at the top of the settings. */
    private val _showSupportCard = MutableStateFlow(true)
    val showSupportCard: StateFlow<Boolean> = _showSupportCard.asStateFlow()

    private val _supportAsked = MutableStateFlow(false)
    val supportAsked: StateFlow<Boolean> = _supportAsked.asStateFlow()

    private val _batteryPromptDismissed = MutableStateFlow(false)
    val batteryPromptDismissed: StateFlow<Boolean> = _batteryPromptDismissed.asStateFlow()

    private val _batterySaverEnabled = MutableStateFlow(false)
    val batterySaverEnabled: StateFlow<Boolean> = _batterySaverEnabled.asStateFlow()

    private val _smartDuplicateDetection = MutableStateFlow(true)
    val smartDuplicateDetection: StateFlow<Boolean> = _smartDuplicateDetection.asStateFlow()

    /** Reserve a download's full size on storage before writing it (see FilePreallocator). */
    private val _preallocateDiskSpace = MutableStateFlow(true)
    val preallocateDiskSpace: StateFlow<Boolean> = _preallocateDiskSpace.asStateFlow()

    private val _nativeSafetyScanEnabled = MutableStateFlow(true)
    val nativeSafetyScanEnabled: StateFlow<Boolean> = _nativeSafetyScanEnabled.asStateFlow()

    private val _bandwidthPriorityMode = MutableStateFlow(false)
    val bandwidthPriorityMode: StateFlow<Boolean> = _bandwidthPriorityMode.asStateFlow()

    private val _resumeInterruptedTransfers = MutableStateFlow(true)
    /** Restart transfers that were running when Android or the phone maker's battery manager stopped Getter. */
    val resumeInterruptedTransfers: StateFlow<Boolean> = _resumeInterruptedTransfers.asStateFlow()

    private val _oemBackgroundAck = MutableStateFlow("")
    /**
     * The phone maker's background setting (Autostart and similar) the user said they turned on. Only used
     * for settings Android has no API for; it stores which one, so a different phone asks again.
     */
    val oemBackgroundAck: StateFlow<String> = _oemBackgroundAck.asStateFlow()

    private val _torrentMaxDownloadKbps = MutableStateFlow(0)
    val torrentMaxDownloadKbps: StateFlow<Int> = _torrentMaxDownloadKbps.asStateFlow()

    private val _torrentMaxUploadKbps = MutableStateFlow(0)
    val torrentMaxUploadKbps: StateFlow<Int> = _torrentMaxUploadKbps.asStateFlow()

    private val _torrentStopSeedingAtRatioOne = MutableStateFlow(true)
    val torrentStopSeedingAtRatioOne: StateFlow<Boolean> = _torrentStopSeedingAtRatioOne.asStateFlow()

    private val _torrentStopSeedingOnMobileData = MutableStateFlow(true)
    val torrentStopSeedingOnMobileData: StateFlow<Boolean> = _torrentStopSeedingOnMobileData.asStateFlow()

    private val _torrentEnableDht = MutableStateFlow(true)
    val torrentEnableDht: StateFlow<Boolean> = _torrentEnableDht.asStateFlow()

    private val _torrentEnablePex = MutableStateFlow(true)
    val torrentEnablePex: StateFlow<Boolean> = _torrentEnablePex.asStateFlow()

    private val _torrentEnableLsd = MutableStateFlow(true)
    val torrentEnableLsd: StateFlow<Boolean> = _torrentEnableLsd.asStateFlow()

    /** Off by default: looking up countries sends peer addresses to an outside service. */
    private val _torrentPeerCountries = MutableStateFlow(false)
    val torrentPeerCountries: StateFlow<Boolean> = _torrentPeerCountries.asStateFlow()

    private val _torrentEncryptionMode = MutableStateFlow(TorrentEncryptionMode.PREFERRED)
    val torrentEncryptionMode: StateFlow<TorrentEncryptionMode> = _torrentEncryptionMode.asStateFlow()

    private val _torrentDefaultSequential = MutableStateFlow(false)
    val torrentDefaultSequential: StateFlow<Boolean> = _torrentDefaultSequential.asStateFlow()

    private val _torrentAutoExportToPublicDownloads = MutableStateFlow(true)
    val torrentAutoExportToPublicDownloads: StateFlow<Boolean> = _torrentAutoExportToPublicDownloads.asStateFlow()

    private val _torrentAutoInjectPublicTrackers = MutableStateFlow(true)
    val torrentAutoInjectPublicTrackers: StateFlow<Boolean> = _torrentAutoInjectPublicTrackers.asStateFlow()

    private val _torrentPublicTrackers = MutableStateFlow(DEFAULT_PUBLIC_TRACKERS)
    val torrentPublicTrackers: StateFlow<List<String>> = _torrentPublicTrackers.asStateFlow()

    private val _torrentTrackersUpdatedAtMs = MutableStateFlow(0L)
    val torrentTrackersUpdatedAtMs: StateFlow<Long> = _torrentTrackersUpdatedAtMs.asStateFlow()

    private val _torrentSortOption = MutableStateFlow("DATE_ADDED")
    val torrentSortOption: StateFlow<String> = _torrentSortOption.asStateFlow()

    private val _torrentSortAscending = MutableStateFlow(false)
    val torrentSortAscending: StateFlow<Boolean> = _torrentSortAscending.asStateFlow()

    private val _torrentVlcTipDismissed = MutableStateFlow(false)
    val torrentVlcTipDismissed: StateFlow<Boolean> = _torrentVlcTipDismissed.asStateFlow()

    private val _autoCheckAppUpdates = MutableStateFlow(true)
    val autoCheckAppUpdates: StateFlow<Boolean> = _autoCheckAppUpdates.asStateFlow()

    private val _lastAppUpdateCheckAtMs = MutableStateFlow(0L)
    val lastAppUpdateCheckAtMs: StateFlow<Long> = _lastAppUpdateCheckAtMs.asStateFlow()

    private val _skippedUpdateVersionCode = MutableStateFlow(0)
    val skippedUpdateVersionCode: StateFlow<Int> = _skippedUpdateVersionCode.asStateFlow()

    private val _backgroundOnboardingShown = MutableStateFlow(false)
    val backgroundOnboardingShown: StateFlow<Boolean> = _backgroundOnboardingShown.asStateFlow()

    private val cellularUsageLock = Any()

    @Volatile
    private var trackedCellularDateKey: String = ""

    @Volatile
    private var lastCellularUsagePersistMs: Long = 0L

    // Every network read adds to this counter, so it is updated without a lock. The value shown in
    // the app (dailyCellularUsedBytes) is refreshed from it a few times a second, not on every read.
    private val dailyCellularBytesLive = AtomicLong(0L)
    private val lastCellularPublishMs = AtomicLong(0L)
    private const val CELLULAR_PUBLISH_INTERVAL_MS = 500L

    private val cachedDateMidnightMs = AtomicLong(0L)

    @Volatile
    private var cachedDateKey: String = ""

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            SiteLogins.init(context)
            val shared = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val isNewInstall = shared.all.isEmpty()
            _deleteActionPreference.value = DeleteActionPreference.fromName(
                shared.getString(KEY_DELETE_ACTION, DeleteActionPreference.ASK_ALWAYS.name)
            )
            _clipboardGrabberEnabled.value = shared.getBoolean(KEY_CLIPBOARD_GRABBER_ENABLED, true)
            _themeChoice.value = ThemeChoice(
                single = AppThemeStyle.fromName(shared.getString(KEY_THEME_STYLE, null)),
                customIsDark = shared.getBoolean(KEY_CUSTOM_THEME_IS_DARK, true),
                followsPhone = shared.getBoolean(KEY_THEME_FOLLOWS_PHONE, false),
                light = shared.getString(KEY_THEME_LIGHT, null)?.let(AppThemeStyle::fromName),
                dark = shared.getString(KEY_THEME_DARK, null)?.let(AppThemeStyle::fromName)
            )
            _fontFamily.value = AppFontFamily.fromName(
                shared.getString(KEY_FONT_FAMILY, AppFontFamily.DEFAULT.name)
            )
            _transferCardSize.value = TransferCardSize.fromName(
                shared.getString(KEY_TRANSFER_CARD_SIZE, TransferCardSize.MEDIUM.name)
            )
            _appIconMatchesTheme.value = shared.getBoolean(KEY_APP_ICON_MATCHES_THEME, false)
            _customThemePrimaryHex.value = shared.getString(KEY_CUSTOM_THEME_PRIMARY_HEX, "#AB47BC") ?: "#AB47BC"
            _showFilePreviews.value = shared.getBoolean(KEY_SHOW_FILE_PREVIEWS, true)
            _maxThreadsPerTask.value = shared.getInt(KEY_MAX_THREADS, 16).coerceIn(1, 32)
            _maxConcurrentDownloads.value = shared.getInt(KEY_MAX_CONCURRENT_TASKS, 3).coerceIn(1, 6)
            _wifiOnlyDownloads.value = shared.getBoolean(KEY_WIFI_ONLY, false)
            _downloadDirectory.value = shared.getString(KEY_DOWNLOAD_DIR, null)
                ?.takeIf { it.isNotBlank() }
                ?: defaultDownloadDirPath()
            _downloadDirectoryTreeUri.value = shared.getString(KEY_DOWNLOAD_DIR_TREE_URI, null)
                ?.takeIf { it.isNotBlank() }
            _categoryFolders.value = SaveFolders.decode(shared.getString(KEY_CATEGORY_FOLDERS, null))
            _nerdModeEnabled.value = shared.getBoolean(KEY_NERD_MODE, false)

            _globalSpeedLimitKbps.value = shared.getInt(KEY_GLOBAL_SPEED_LIMIT_KBPS, 0).coerceAtLeast(0)
            _throttleOnlyOnMetered.value = shared.getBoolean(KEY_THROTTLE_ONLY_METERED, false)
            _schedulerEnabled.value = shared.getBoolean(KEY_SCHEDULER_ENABLED, false)
            _schedulerStartMinute.value = shared.getInt(KEY_SCHEDULER_START_MIN, 120).coerceIn(0, 1439)
            _schedulerEndMinute.value = shared.getInt(KEY_SCHEDULER_END_MIN, 360).coerceIn(0, 1439)
            // New users start with Cloudflare, and the setup window tells them. Whoever updates keeps what they had.
            if (isNewInstall) shared.edit().putString(KEY_DNS_PROVIDER, DnsProvider.CLOUDFLARE.name).apply()
            _dnsProvider.value = DnsProvider.fromName(shared.getString(KEY_DNS_PROVIDER, DnsProvider.SYSTEM.name))
            _proxyType.value = ProxyType.fromName(shared.getString(KEY_PROXY_TYPE, ProxyType.DIRECT.name))
            _proxyHost.value = shared.getString(KEY_PROXY_HOST, "").orEmpty()
            _proxyPort.value = shared.getInt(KEY_PROXY_PORT, 8080).coerceIn(1, 65535)
            _proxyUsername.value = shared.getString(KEY_PROXY_USERNAME, "").orEmpty()
            _proxyPassword.value = shared.getString(KEY_PROXY_PASSWORD, "").orEmpty()
            _realDebridApiKey.value = shared.getString(KEY_REAL_DEBRID_KEY, "").orEmpty()
            _allDebridApiKey.value = shared.getString(KEY_ALL_DEBRID_KEY, "").orEmpty()

            _browserShieldEnabled.value = shared.getBoolean(KEY_BROWSER_SHIELD_ENABLED, true)
            // Before the three-way mode existed this was an on/off switch: off maps to OFF, on to NORMAL.
            val popupMode = PopupBlockMode.fromName(shared.getString(KEY_BROWSER_POPUP_BLOCK_MODE, null))
                ?: if (shared.getBoolean(KEY_BROWSER_BLOCK_SCRIPT_POPUPS, true)) PopupBlockMode.NORMAL else PopupBlockMode.OFF
            _browserPopupBlockMode.value = popupMode
            _browserBlockScriptPopups.value = popupMode != PopupBlockMode.OFF
            _browserAllowOncePrompt.value = shared.getBoolean(KEY_BROWSER_ALLOW_ONCE_PROMPT, true)
            _browserWhitelistedHosts.value = shared.getStringSet(KEY_BROWSER_WHITELISTED_HOSTS, emptySet())
                ?.map { it.trim().lowercase().removePrefix("www.") }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
            _browserTrustedPopupHosts.value = shared.getStringSet(KEY_BROWSER_TRUSTED_POPUP_HOSTS, emptySet())
                ?.map { it.trim().lowercase().removePrefix("www.") }
                ?.filter { it.isNotBlank() }
                ?.toSet()
                ?: emptySet()
            _browserGentleHosts.value = shared.getStringSet(KEY_BROWSER_GENTLE_HOSTS, emptySet())?.toSet().orEmpty()
            _browserLiteHosts.value = shared.getStringSet(KEY_BROWSER_LITE_HOSTS, emptySet())?.toSet() ?: emptySet()
            _browserSearchEngine.value = BrowserSearchEngine.fromName(
                shared.getString(KEY_BROWSER_SEARCH_ENGINE, BrowserSearchEngine.GOOGLE.name)
            )
            _browserForceDarkWeb.value = shared.getBoolean(KEY_BROWSER_FORCE_DARK, false)
            _browserKeepHistory.value = shared.getBoolean(KEY_BROWSER_KEEP_HISTORY, true)
            _browserSearchSuggestions.value = shared.getBoolean(KEY_BROWSER_SEARCH_SUGGESTIONS, true)
            _browserTextZoom.value = shared.getInt(KEY_BROWSER_TEXT_ZOOM, 100).coerceIn(50, 200)
            _adblockLists.value = shared.getString(KEY_ADBLOCK_LISTS, null).orEmpty()

            _pauseOnMeteredData.value = shared.getBoolean(KEY_PAUSE_ON_METERED_DATA, false)
            _dailyCellularCapMb.value = shared.getInt(KEY_DAILY_CELLULAR_CAP_MB, 0).coerceAtLeast(0)
            _perTaskCellularCapMb.value = shared.getInt(KEY_PER_TASK_CELLULAR_CAP_MB, 0).coerceAtLeast(0)
            _freeNightDataEnabled.value = shared.getBoolean(KEY_FREE_NIGHT_DATA_ENABLED, false)
            _freeNightStartMinute.value = shared.getInt(KEY_FREE_NIGHT_START_MIN, 0).coerceIn(0, 1439)
            _freeNightEndMinute.value = shared.getInt(KEY_FREE_NIGHT_END_MIN, 360).coerceIn(0, 1439)
            _autoResumeOnReconnect.value = shared.getBoolean(KEY_AUTO_RESUME_ON_RECONNECT, true)
            _autoRefreshExpiredLinks.value = shared.getBoolean(KEY_AUTO_REFRESH_EXPIRED_LINKS, true)
            _batteryPromptDismissed.value = shared.getBoolean(KEY_BATTERY_PROMPT_DISMISSED, false)
            _showSupportCard.value = shared.getBoolean(KEY_SHOW_SUPPORT_CARD, true)
            _supportAsked.value = shared.getBoolean(KEY_SUPPORT_ASKED, false)
            _batterySaverEnabled.value = shared.getBoolean(KEY_BATTERY_SAVER_ENABLED, false)
            _smartDuplicateDetection.value = shared.getBoolean(KEY_SMART_DUPLICATE_DETECTION, true)
            _preallocateDiskSpace.value = shared.getBoolean(KEY_PREALLOCATE_DISK_SPACE, true)
            _nativeSafetyScanEnabled.value = shared.getBoolean(KEY_NATIVE_SAFETY_SCAN_ENABLED, true)
            _bandwidthPriorityMode.value = shared.getBoolean(KEY_BANDWIDTH_PRIORITY_MODE, false)
            if (shared.contains(KEY_BATTERY_UNRESTRICTED_CONFIRMED) || shared.contains(KEY_DATA_UNRESTRICTED_CONFIRMED)) {
                shared.edit()
                    .remove(KEY_BATTERY_UNRESTRICTED_CONFIRMED)
                    .remove(KEY_DATA_UNRESTRICTED_CONFIRMED)
                    .apply()
            }
            _resumeInterruptedTransfers.value = shared.getBoolean(KEY_RESUME_INTERRUPTED_TRANSFERS, true)
            _oemBackgroundAck.value = shared.getString(KEY_OEM_BACKGROUND_ACK, "").orEmpty()

            _torrentMaxDownloadKbps.value = shared.getInt(KEY_TORRENT_MAX_DL_KBPS, 0).coerceAtLeast(0)
            _torrentMaxUploadKbps.value = shared.getInt(KEY_TORRENT_MAX_UL_KBPS, 0).coerceAtLeast(0)
            _torrentStopSeedingAtRatioOne.value = shared.getBoolean(KEY_TORRENT_STOP_AT_RATIO_ONE, true)
            _torrentStopSeedingOnMobileData.value = shared.getBoolean(KEY_TORRENT_STOP_SEED_ON_MOBILE, true)
            _torrentEnableDht.value = shared.getBoolean(KEY_TORRENT_ENABLE_DHT, true)
            _torrentEnablePex.value = shared.getBoolean(KEY_TORRENT_ENABLE_PEX, true)
            _torrentEnableLsd.value = shared.getBoolean(KEY_TORRENT_ENABLE_LSD, true)
            _torrentPeerCountries.value = shared.getBoolean(KEY_TORRENT_PEER_COUNTRIES, false)
            _torrentEncryptionMode.value = TorrentEncryptionMode.fromName(
                shared.getString(KEY_TORRENT_ENCRYPTION_MODE, TorrentEncryptionMode.PREFERRED.name)
            )
            _torrentDefaultSequential.value = shared.getBoolean(KEY_TORRENT_DEFAULT_SEQUENTIAL, false)
            _torrentAutoExportToPublicDownloads.value = shared.getBoolean(KEY_TORRENT_AUTO_EXPORT_PUBLIC, true)
            _torrentAutoInjectPublicTrackers.value = shared.getBoolean(KEY_TORRENT_AUTO_INJECT_TRACKERS, true)
            val savedTrackersRaw = shared.getString(KEY_TORRENT_PUBLIC_TRACKERS_LIST, null)
            _torrentPublicTrackers.value = savedTrackersRaw
                ?.lineSequence()
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() }
                ?.distinct()
                ?.toList()
                ?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_PUBLIC_TRACKERS
            _torrentTrackersUpdatedAtMs.value = shared.getLong(KEY_TORRENT_TRACKERS_UPDATED_AT, 0L)
            _torrentSortOption.value = shared.getString(KEY_TORRENT_SORT_OPTION, "DATE_ADDED") ?: "DATE_ADDED"
            _torrentSortAscending.value = shared.getBoolean(KEY_TORRENT_SORT_ASCENDING, false)
            _torrentVlcTipDismissed.value = shared.getBoolean(KEY_TORRENT_VLC_TIP_DISMISSED, false)

            _autoCheckAppUpdates.value = shared.getBoolean(KEY_AUTO_CHECK_APP_UPDATES, true)
            _lastAppUpdateCheckAtMs.value = shared.getLong(KEY_LAST_APP_UPDATE_CHECK_MS, 0L)
            _skippedUpdateVersionCode.value = shared.getInt(KEY_SKIPPED_UPDATE_VERSION_CODE, 0)
            _backgroundOnboardingShown.value = shared.getBoolean(KEY_BACKGROUND_ONBOARDING_SHOWN, false)

            val todayKey = currentLocalDateKey()
            val storedDateKey = shared.getString(KEY_DAILY_CELLULAR_DATE_KEY, "").orEmpty()
            trackedCellularDateKey = todayKey
            if (storedDateKey == todayKey) {
                val stored = shared.getLong(KEY_DAILY_CELLULAR_USED_BYTES, 0L).coerceAtLeast(0L)
                dailyCellularBytesLive.set(stored)
                _dailyCellularUsedBytes.value = stored
            } else {
                dailyCellularBytesLive.set(0L)
                _dailyCellularUsedBytes.value = 0L
                shared.edit()
                    .putString(KEY_DAILY_CELLULAR_DATE_KEY, todayKey)
                    .putLong(KEY_DAILY_CELLULAR_USED_BYTES, 0L)
                    .apply()
            }
            prefs = shared
        }
    }

    fun defaultDownloadDirPath(): String {
        return runCatching {
            val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            File(publicDownloads, "Getter").absolutePath
        }.getOrDefault("/storage/emulated/0/Download/Getter")
    }

    fun setDeleteActionPreference(preference: DeleteActionPreference) {
        _deleteActionPreference.value = preference
        prefs?.edit()?.putString(KEY_DELETE_ACTION, preference.name)?.apply()
    }

    fun resetDeleteActionPreference() {
        setDeleteActionPreference(DeleteActionPreference.ASK_ALWAYS)
    }

    fun setClipboardGrabberEnabled(enabled: Boolean) {
        _clipboardGrabberEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_CLIPBOARD_GRABBER_ENABLED, enabled)?.apply()
    }

    fun setThemeChoice(choice: ThemeChoice) {
        _themeChoice.value = choice
        prefs?.edit()
            ?.putString(KEY_THEME_STYLE, choice.single.name)
            ?.putBoolean(KEY_CUSTOM_THEME_IS_DARK, choice.customIsDark)
            ?.putBoolean(KEY_THEME_FOLLOWS_PHONE, choice.followsPhone)
            ?.putString(KEY_THEME_LIGHT, choice.light?.name)
            ?.putString(KEY_THEME_DARK, choice.dark?.name)
            ?.apply()
    }

    fun setAppIconMatchesTheme(matches: Boolean) {
        _appIconMatchesTheme.value = matches
        prefs?.edit()?.putBoolean(KEY_APP_ICON_MATCHES_THEME, matches)?.apply()
    }

    fun setCustomThemePrimaryHex(hex: String) {
        _customThemePrimaryHex.value = hex
        prefs?.edit()?.putString(KEY_CUSTOM_THEME_PRIMARY_HEX, hex)?.apply()
    }

    fun setFontFamily(font: AppFontFamily) {
        _fontFamily.value = font
        prefs?.edit()?.putString(KEY_FONT_FAMILY, font.name)?.apply()
    }

    fun setTransferCardSize(size: TransferCardSize) {
        _transferCardSize.value = size
        prefs?.edit()?.putString(KEY_TRANSFER_CARD_SIZE, size.name)?.apply()
    }

    fun setShowFilePreviews(enabled: Boolean) {
        _showFilePreviews.value = enabled
        prefs?.edit()?.putBoolean(KEY_SHOW_FILE_PREVIEWS, enabled)?.apply()
    }

    fun setMaxThreadsPerTask(threads: Int) {
        val clamped = threads.coerceIn(1, 32)
        _maxThreadsPerTask.value = clamped
        prefs?.edit()?.putInt(KEY_MAX_THREADS, clamped)?.apply()
    }

    fun setMaxConcurrentDownloads(limit: Int) {
        val clamped = limit.coerceIn(1, 6)
        _maxConcurrentDownloads.value = clamped
        prefs?.edit()?.putInt(KEY_MAX_CONCURRENT_TASKS, clamped)?.apply()
    }

    fun setWifiOnlyDownloads(enabled: Boolean) {
        _wifiOnlyDownloads.value = enabled
        prefs?.edit()?.putBoolean(KEY_WIFI_ONLY, enabled)?.apply()
    }

    fun setDownloadDirectory(path: String) {
        val clean = path.trim().ifBlank { defaultDownloadDirPath() }
        _downloadDirectory.value = clean
        _downloadDirectoryTreeUri.value = null
        prefs?.edit()
            ?.putString(KEY_DOWNLOAD_DIR, clean)
            ?.remove(KEY_DOWNLOAD_DIR_TREE_URI)
            ?.apply()
    }

    fun setDownloadDirectorySelection(path: String?, treeUri: String?) {
        val cleanPath = path?.trim()?.takeIf { it.isNotBlank() } ?: defaultDownloadDirPath()
        val cleanTree = treeUri?.trim()?.takeIf { it.isNotBlank() }
        _downloadDirectory.value = cleanPath
        _downloadDirectoryTreeUri.value = cleanTree
        prefs?.edit()?.apply {
            putString(KEY_DOWNLOAD_DIR, cleanPath)
            if (cleanTree != null) {
                putString(KEY_DOWNLOAD_DIR_TREE_URI, cleanTree)
            } else {
                remove(KEY_DOWNLOAD_DIR_TREE_URI)
            }
            apply()
        }
    }

    /** Null puts the files of [category] into the save folder again. */
    fun setCategoryFolder(category: DownloadCategory, folder: SaveFolder?) {
        val folders = if (folder == null) _categoryFolders.value - category else _categoryFolders.value + (category to folder)
        _categoryFolders.value = folders
        prefs?.edit()?.putString(KEY_CATEGORY_FOLDERS, SaveFolders.encode(folders))?.apply()
    }

    fun resetDownloadDirectory() {
        setDownloadDirectorySelection(defaultDownloadDirPath(), null)
    }

    fun setNerdModeEnabled(enabled: Boolean) {
        _nerdModeEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_NERD_MODE, enabled)?.apply()
    }

    fun setGlobalSpeedLimitKbps(kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        _globalSpeedLimitKbps.value = sanitized
        prefs?.edit()?.putInt(KEY_GLOBAL_SPEED_LIMIT_KBPS, sanitized)?.apply()
    }

    fun setThrottleOnlyOnMetered(enabled: Boolean) {
        _throttleOnlyOnMetered.value = enabled
        prefs?.edit()?.putBoolean(KEY_THROTTLE_ONLY_METERED, enabled)?.apply()
    }

    fun setSchedulerConfig(enabled: Boolean, startMinute: Int, endMinute: Int) {
        val sMin = startMinute.coerceIn(0, 1439)
        val eMin = endMinute.coerceIn(0, 1439)
        _schedulerEnabled.value = enabled
        _schedulerStartMinute.value = sMin
        _schedulerEndMinute.value = eMin
        prefs?.edit()
            ?.putBoolean(KEY_SCHEDULER_ENABLED, enabled)
            ?.putInt(KEY_SCHEDULER_START_MIN, sMin)
            ?.putInt(KEY_SCHEDULER_END_MIN, eMin)
            ?.apply()
    }

    fun setDnsProvider(provider: DnsProvider) {
        _dnsProvider.value = provider
        prefs?.edit()?.putString(KEY_DNS_PROVIDER, provider.name)?.apply()
    }

    fun setProxyConfig(
        type: ProxyType,
        host: String,
        port: Int,
        username: String,
        password: String
    ) {
        val cleanHost = host.trim()
        val clampedPort = port.coerceIn(1, 65535)
        _proxyType.value = type
        _proxyHost.value = cleanHost
        _proxyPort.value = clampedPort
        _proxyUsername.value = username.trim()
        _proxyPassword.value = password
        prefs?.edit()
            ?.putString(KEY_PROXY_TYPE, type.name)
            ?.putString(KEY_PROXY_HOST, cleanHost)
            ?.putInt(KEY_PROXY_PORT, clampedPort)
            ?.putString(KEY_PROXY_USERNAME, username.trim())
            ?.putString(KEY_PROXY_PASSWORD, password)
            ?.apply()
    }

    fun setRealDebridApiKey(key: String) {
        val clean = key.trim()
        _realDebridApiKey.value = clean
        prefs?.edit()?.putString(KEY_REAL_DEBRID_KEY, clean)?.apply()
    }

    fun setAllDebridApiKey(key: String) {
        val clean = key.trim()
        _allDebridApiKey.value = clean
        prefs?.edit()?.putString(KEY_ALL_DEBRID_KEY, clean)?.apply()
    }

    fun setBrowserShieldEnabled(enabled: Boolean) {
        _browserShieldEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_BROWSER_SHIELD_ENABLED, enabled)?.apply()
    }

    fun setBrowserBlockScriptPopups(enabled: Boolean) {
        setBrowserPopupBlockMode(if (enabled) PopupBlockMode.NORMAL else PopupBlockMode.OFF)
    }

    fun setBrowserPopupBlockMode(mode: PopupBlockMode) {
        _browserPopupBlockMode.value = mode
        _browserBlockScriptPopups.value = mode != PopupBlockMode.OFF
        prefs?.edit()
            ?.putString(KEY_BROWSER_POPUP_BLOCK_MODE, mode.name)
            ?.putBoolean(KEY_BROWSER_BLOCK_SCRIPT_POPUPS, mode != PopupBlockMode.OFF)
            ?.apply()
    }

    fun setBrowserAllowOncePrompt(enabled: Boolean) {
        _browserAllowOncePrompt.value = enabled
        prefs?.edit()?.putBoolean(KEY_BROWSER_ALLOW_ONCE_PROMPT, enabled)?.apply()
    }

    fun setHostWhitelisted(host: String, whitelisted: Boolean) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isEmpty()) return
        synchronized(hostSetsLock) {
            var updatedSnapshot: Set<String> = emptySet()
            _browserWhitelistedHosts.update { current ->
                current.toMutableSet().apply {
                    if (whitelisted) add(cleanHost) else remove(cleanHost)
                }.toSet().also { updatedSnapshot = it }
            }
            prefs?.edit()?.putStringSet(KEY_BROWSER_WHITELISTED_HOSTS, updatedSnapshot)?.apply()
        }
    }

    /** Lite mode for a site. With [save] off, as in an Incognito tab, it lasts until Getter is closed. */
    fun setHostLite(host: String, lite: Boolean, save: Boolean) = setHostIn(_browserLiteHosts, KEY_BROWSER_LITE_HOSTS, host, lite, save)

    /** Only the gentle filter lists for a site. [save] works as for [setHostLite]. */
    fun setHostGentle(host: String, gentle: Boolean, save: Boolean) =
        setHostIn(_browserGentleHosts, KEY_BROWSER_GENTLE_HOSTS, host, gentle, save)

    private fun setHostIn(hosts: MutableStateFlow<Set<String>>, key: String, host: String, on: Boolean, save: Boolean) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isEmpty()) return
        synchronized(hostSetsLock) {
            hosts.update { if (on) it + cleanHost else it - cleanHost }
            val saved = prefs?.getStringSet(key, emptySet()).orEmpty()
            // Turning it off counts everywhere, or it would be back after a restart.
            val updated = if (!on) saved - cleanHost else if (save) saved + cleanHost else saved
            if (updated != saved) prefs?.edit()?.putStringSet(key, updated)?.apply()
        }
    }

    fun setHostTrustedForPopups(host: String, trusted: Boolean) {
        val cleanHost = host.trim().lowercase().removePrefix("www.")
        if (cleanHost.isEmpty()) return
        synchronized(hostSetsLock) {
            var updatedSnapshot: Set<String> = emptySet()
            _browserTrustedPopupHosts.update { current ->
                current.toMutableSet().apply {
                    if (trusted) add(cleanHost) else remove(cleanHost)
                }.toSet().also { updatedSnapshot = it }
            }
            prefs?.edit()?.putStringSet(KEY_BROWSER_TRUSTED_POPUP_HOSTS, updatedSnapshot)?.apply()
        }
    }

    fun isAutoTrustedCloudHost(host: String): Boolean {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        return DEFAULT_TRUSTED_CLOUD_HOSTS.any { entry ->
            clean == entry || clean.endsWith(".$entry")
        }
    }

    private val DEFAULT_TRUSTED_VIDEO_HOSTS: Set<String> = setOf(
        "youtube.com",
        "youtube-nocookie.com",
        "youtu.be",
        "vimeo.com",
        "dailymotion.com",
        "twitch.tv"
    )

    fun isHostTrustedForPopups(
        host: String,
        customTrustedHosts: Set<String> = _browserTrustedPopupHosts.value
    ): Boolean {
        val clean = host.trim().lowercase().removePrefix("www.")
        if (clean.isEmpty()) return false
        if (isAutoTrustedCloudHost(clean)) return true
        if (DEFAULT_TRUSTED_VIDEO_HOSTS.any { clean == it || clean.endsWith(".$it") }) return true
        return customTrustedHosts.any { entry ->
            val cleanEntry = entry.trim().lowercase().removePrefix("www.")
            cleanEntry.isNotEmpty() && (clean == cleanEntry || clean.endsWith(".$cleanEntry"))
        }
    }

    fun setBrowserSearchEngine(engine: BrowserSearchEngine) {
        _browserSearchEngine.value = engine
        prefs?.edit()?.putString(KEY_BROWSER_SEARCH_ENGINE, engine.name)?.apply()
    }

    fun setBrowserForceDarkWeb(enabled: Boolean) {
        _browserForceDarkWeb.value = enabled
        prefs?.edit()?.putBoolean(KEY_BROWSER_FORCE_DARK, enabled)?.apply()
    }

    fun setBrowserKeepHistory(enabled: Boolean) {
        _browserKeepHistory.value = enabled
        prefs?.edit()?.putBoolean(KEY_BROWSER_KEEP_HISTORY, enabled)?.apply()
    }

    fun setBrowserSearchSuggestions(enabled: Boolean) {
        _browserSearchSuggestions.value = enabled
        prefs?.edit()?.putBoolean(KEY_BROWSER_SEARCH_SUGGESTIONS, enabled)?.apply()
    }

    fun setBrowserTextZoom(percent: Int) {
        val clean = percent.coerceIn(50, 200)
        _browserTextZoom.value = clean
        prefs?.edit()?.putInt(KEY_BROWSER_TEXT_ZOOM, clean)?.apply()
    }

    fun setAdblockLists(lists: String) {
        _adblockLists.value = lists
        prefs?.edit()?.putString(KEY_ADBLOCK_LISTS, lists)?.apply()
    }

    fun getLastIgnoredClipboardUrl(): String {
        return prefs?.getString(KEY_LAST_IGNORED_CLIPBOARD_URL, "").orEmpty()
    }

    fun setLastIgnoredClipboardUrl(url: String) {
        prefs?.edit()?.putString(KEY_LAST_IGNORED_CLIPBOARD_URL, url)?.apply()
    }

    fun setPauseOnMeteredData(enabled: Boolean) {
        _pauseOnMeteredData.value = enabled
        prefs?.edit()?.putBoolean(KEY_PAUSE_ON_METERED_DATA, enabled)?.apply()
    }

    fun setDailyCellularCapMb(capMb: Int) {
        val clamped = capMb.coerceAtLeast(0)
        _dailyCellularCapMb.value = clamped
        prefs?.edit()?.putInt(KEY_DAILY_CELLULAR_CAP_MB, clamped)?.apply()
    }

    fun setPerTaskCellularCapMb(capMb: Int) {
        val clamped = capMb.coerceAtLeast(0)
        _perTaskCellularCapMb.value = clamped
        prefs?.edit()?.putInt(KEY_PER_TASK_CELLULAR_CAP_MB, clamped)?.apply()
    }

    fun setFreeNightDataConfig(enabled: Boolean, startMinute: Int, endMinute: Int) {
        val sMin = startMinute.coerceIn(0, 1439)
        val eMin = endMinute.coerceIn(0, 1439)
        _freeNightDataEnabled.value = enabled
        _freeNightStartMinute.value = sMin
        _freeNightEndMinute.value = eMin
        prefs?.edit()
            ?.putBoolean(KEY_FREE_NIGHT_DATA_ENABLED, enabled)
            ?.putInt(KEY_FREE_NIGHT_START_MIN, sMin)
            ?.putInt(KEY_FREE_NIGHT_END_MIN, eMin)
            ?.apply()
    }

    fun setAutoResumeOnReconnect(enabled: Boolean) {
        _autoResumeOnReconnect.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_RESUME_ON_RECONNECT, enabled)?.apply()
    }

    fun setAutoRefreshExpiredLinks(enabled: Boolean) {
        _autoRefreshExpiredLinks.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_REFRESH_EXPIRED_LINKS, enabled)?.apply()
    }

    fun setShowSupportCard(show: Boolean) {
        _showSupportCard.value = show
        prefs?.edit()?.putBoolean(KEY_SHOW_SUPPORT_CARD, show)?.apply()
    }

    fun setSupportAsked() {
        _supportAsked.value = true
        prefs?.edit()?.putBoolean(KEY_SUPPORT_ASKED, true)?.apply()
    }

    fun setBatteryPromptDismissed(dismissed: Boolean) {
        _batteryPromptDismissed.value = dismissed
        prefs?.edit()?.putBoolean(KEY_BATTERY_PROMPT_DISMISSED, dismissed)?.apply()
    }

    fun setBatterySaverEnabled(enabled: Boolean) {
        _batterySaverEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_BATTERY_SAVER_ENABLED, enabled)?.apply()
    }

    fun setSmartDuplicateDetection(enabled: Boolean) {
        _smartDuplicateDetection.value = enabled
        prefs?.edit()?.putBoolean(KEY_SMART_DUPLICATE_DETECTION, enabled)?.apply()
    }

    fun setPreallocateDiskSpace(enabled: Boolean) {
        _preallocateDiskSpace.value = enabled
        prefs?.edit()?.putBoolean(KEY_PREALLOCATE_DISK_SPACE, enabled)?.apply()
    }

    fun setNativeSafetyScanEnabled(enabled: Boolean) {
        _nativeSafetyScanEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_NATIVE_SAFETY_SCAN_ENABLED, enabled)?.apply()
    }

    fun setBandwidthPriorityMode(enabled: Boolean) {
        _bandwidthPriorityMode.value = enabled
        prefs?.edit()?.putBoolean(KEY_BANDWIDTH_PRIORITY_MODE, enabled)?.apply()
    }

    fun setResumeInterruptedTransfers(enabled: Boolean) {
        _resumeInterruptedTransfers.value = enabled
        prefs?.edit()?.putBoolean(KEY_RESUME_INTERRUPTED_TRANSFERS, enabled)?.apply()
    }

    fun setOemBackgroundAck(oemKey: String) {
        _oemBackgroundAck.value = oemKey
        prefs?.edit()?.putString(KEY_OEM_BACKGROUND_ACK, oemKey)?.apply()
    }

    fun setTorrentMaxDownloadKbps(kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        _torrentMaxDownloadKbps.value = sanitized
        prefs?.edit()?.putInt(KEY_TORRENT_MAX_DL_KBPS, sanitized)?.apply()
    }

    fun setTorrentMaxUploadKbps(kbps: Int) {
        val sanitized = kbps.coerceAtLeast(0)
        _torrentMaxUploadKbps.value = sanitized
        prefs?.edit()?.putInt(KEY_TORRENT_MAX_UL_KBPS, sanitized)?.apply()
    }

    fun setTorrentStopSeedingAtRatioOne(enabled: Boolean) {
        _torrentStopSeedingAtRatioOne.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_STOP_AT_RATIO_ONE, enabled)?.apply()
    }

    fun setTorrentStopSeedingOnMobileData(enabled: Boolean) {
        _torrentStopSeedingOnMobileData.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_STOP_SEED_ON_MOBILE, enabled)?.apply()
    }

    fun setTorrentEnableDht(enabled: Boolean) {
        _torrentEnableDht.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_ENABLE_DHT, enabled)?.apply()
    }

    fun setTorrentEnablePex(enabled: Boolean) {
        _torrentEnablePex.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_ENABLE_PEX, enabled)?.apply()
    }

    fun setTorrentEnableLsd(enabled: Boolean) {
        _torrentEnableLsd.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_ENABLE_LSD, enabled)?.apply()
    }

    fun setTorrentPeerCountries(enabled: Boolean) {
        _torrentPeerCountries.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_PEER_COUNTRIES, enabled)?.apply()
    }

    fun setTorrentEncryptionMode(mode: TorrentEncryptionMode) {
        _torrentEncryptionMode.value = mode
        prefs?.edit()?.putString(KEY_TORRENT_ENCRYPTION_MODE, mode.name)?.apply()
    }

    fun setTorrentDefaultSequential(enabled: Boolean) {
        _torrentDefaultSequential.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_DEFAULT_SEQUENTIAL, enabled)?.apply()
    }

    fun setTorrentAutoExportToPublicDownloads(enabled: Boolean) {
        _torrentAutoExportToPublicDownloads.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_AUTO_EXPORT_PUBLIC, enabled)?.apply()
    }

    fun setTorrentAutoInjectPublicTrackers(enabled: Boolean) {
        _torrentAutoInjectPublicTrackers.value = enabled
        prefs?.edit()?.putBoolean(KEY_TORRENT_AUTO_INJECT_TRACKERS, enabled)?.apply()
    }

    fun setTorrentPublicTrackers(trackers: List<String>, updatedAtMs: Long = System.currentTimeMillis()) {
        val cleaned = trackers.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val effective = cleaned.ifEmpty { DEFAULT_PUBLIC_TRACKERS }
        _torrentPublicTrackers.value = effective
        _torrentTrackersUpdatedAtMs.value = updatedAtMs
        prefs?.edit()
            ?.putString(KEY_TORRENT_PUBLIC_TRACKERS_LIST, effective.joinToString("\n"))
            ?.putLong(KEY_TORRENT_TRACKERS_UPDATED_AT, updatedAtMs)
            ?.apply()
    }

    fun setTorrentSortConfig(optionName: String, ascending: Boolean) {
        _torrentSortOption.value = optionName
        _torrentSortAscending.value = ascending
        prefs?.edit()
            ?.putString(KEY_TORRENT_SORT_OPTION, optionName)
            ?.putBoolean(KEY_TORRENT_SORT_ASCENDING, ascending)
            ?.apply()
    }

    fun setTorrentVlcTipDismissed(dismissed: Boolean) {
        _torrentVlcTipDismissed.value = dismissed
        prefs?.edit()?.putBoolean(KEY_TORRENT_VLC_TIP_DISMISSED, dismissed)?.apply()
    }

    fun setAutoCheckAppUpdates(enabled: Boolean) {
        _autoCheckAppUpdates.value = enabled
        prefs?.edit()?.putBoolean(KEY_AUTO_CHECK_APP_UPDATES, enabled)?.apply()
    }

    fun recordAppUpdateCheckedNow(timestampMs: Long = System.currentTimeMillis()) {
        _lastAppUpdateCheckAtMs.value = timestampMs
        prefs?.edit()?.putLong(KEY_LAST_APP_UPDATE_CHECK_MS, timestampMs)?.apply()
    }

    fun setSkippedUpdateVersionCode(versionCode: Int) {
        _skippedUpdateVersionCode.value = versionCode
        prefs?.edit()?.putInt(KEY_SKIPPED_UPDATE_VERSION_CODE, versionCode)?.apply()
    }

    fun isAnyMobileDataLimitEnabled(): Boolean {
        return _wifiOnlyDownloads.value ||
            _pauseOnMeteredData.value ||
            _dailyCellularCapMb.value > 0 ||
            _perTaskCellularCapMb.value > 0
    }

    fun disableAllMobileDataLimits() {
        setWifiOnlyDownloads(false)
        setPauseOnMeteredData(false)
        setDailyCellularCapMb(0)
        setPerTaskCellularCapMb(0)
    }

    fun isInFreeNightDataWindow(): Boolean {
        if (!_freeNightDataEnabled.value) return false
        return DownloadScheduler.isWithinScheduleWindow(
            _freeNightStartMinute.value,
            _freeNightEndMinute.value
        )
    }

    fun checkAndRolloverDailyCellularUsageIfNeeded(): Long {
        val today = currentLocalDateKey()
        synchronized(cellularUsageLock) {
            rolloverCellularDayLocked(today)
            val current = dailyCellularBytesLive.get()
            _dailyCellularUsedBytes.value = current
            return current
        }
    }

    // Starts a new day's count when the date has changed. Callers hold cellularUsageLock.
    private fun rolloverCellularDayLocked(today: String) {
        if (trackedCellularDateKey == today) return
        trackedCellularDateKey = today
        dailyCellularBytesLive.set(0L)
        _dailyCellularUsedBytes.value = 0L
        prefs?.edit()
            ?.putString(KEY_DAILY_CELLULAR_DATE_KEY, today)
            ?.putLong(KEY_DAILY_CELLULAR_USED_BYTES, 0L)
            ?.apply()
    }

    fun recordCellularBytesTransferred(deltaBytes: Long): Long {
        if (deltaBytes <= 0L) return checkAndRolloverDailyCellularUsageIfNeeded()
        val today = currentLocalDateKey()
        if (trackedCellularDateKey != today) {
            synchronized(cellularUsageLock) { rolloverCellularDayLocked(today) }
        }
        val updated = dailyCellularBytesLive.addAndGet(deltaBytes).coerceAtLeast(0L)
        val nowMs = System.currentTimeMillis()
        val lastPublish = lastCellularPublishMs.get()
        if (nowMs - lastPublish >= CELLULAR_PUBLISH_INTERVAL_MS &&
            lastCellularPublishMs.compareAndSet(lastPublish, nowMs)
        ) {
            synchronized(cellularUsageLock) {
                val current = dailyCellularBytesLive.get()
                _dailyCellularUsedBytes.value = current
                if (nowMs - lastCellularUsagePersistMs >= 2_000L) {
                    lastCellularUsagePersistMs = nowMs
                    prefs?.edit()
                        ?.putString(KEY_DAILY_CELLULAR_DATE_KEY, trackedCellularDateKey)
                        ?.putLong(KEY_DAILY_CELLULAR_USED_BYTES, current)
                        ?.apply()
                }
            }
        }
        return updated
    }

    fun flushDailyCellularUsage() {
        val today = currentLocalDateKey()
        synchronized(cellularUsageLock) {
            rolloverCellularDayLocked(today)
            val current = dailyCellularBytesLive.get()
            _dailyCellularUsedBytes.value = current
            prefs?.edit()
                ?.putString(KEY_DAILY_CELLULAR_DATE_KEY, today)
                ?.putLong(KEY_DAILY_CELLULAR_USED_BYTES, current)
                ?.apply()
        }
    }

    fun resetDailyCellularUsage() {
        val today = currentLocalDateKey()
        synchronized(cellularUsageLock) {
            trackedCellularDateKey = today
            dailyCellularBytesLive.set(0L)
            _dailyCellularUsedBytes.value = 0L
            lastCellularUsagePersistMs = System.currentTimeMillis()
            prefs?.edit()
                ?.putString(KEY_DAILY_CELLULAR_DATE_KEY, today)
                ?.putLong(KEY_DAILY_CELLULAR_USED_BYTES, 0L)
                ?.apply()
        }
    }

    fun setBackgroundOnboardingShown(shown: Boolean) {
        _backgroundOnboardingShown.value = shown
        prefs?.edit()?.putBoolean(KEY_BACKGROUND_ONBOARDING_SHOWN, shown)?.apply()
    }

    private fun currentLocalDateKey(): String {
        val now = System.currentTimeMillis()
        val cachedUntil = cachedDateMidnightMs.get()
        val existingKey = cachedDateKey
        if (now < cachedUntil && existingKey.isNotEmpty()) {
            return existingKey
        }
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val year = cal.get(java.util.Calendar.YEAR)
        val month = cal.get(java.util.Calendar.MONTH) + 1
        val day = cal.get(java.util.Calendar.DAY_OF_MONTH)
        val key = "$year-$month-$day"
        cal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        cal.set(java.util.Calendar.MINUTE, 59)
        cal.set(java.util.Calendar.SECOND, 59)
        cal.set(java.util.Calendar.MILLISECOND, 999)
        cachedDateKey = key
        cachedDateMidnightMs.set(cal.timeInMillis + 1L)
        return key
    }
}
