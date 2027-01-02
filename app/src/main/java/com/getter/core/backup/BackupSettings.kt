package com.getter.core.backup

import com.getter.core.I18n
import com.getter.core.UserPreferencesManager as Prefs

internal enum class SettingType { SWITCH, NUMBER, TEXT, TEXTS }

/** Which settings go into a backup. A setting of the wrong type would crash the next start, so each has its type here. */
internal object BackupSettings {
    val secrets = setOf(Prefs.KEY_PROXY_PASSWORD, Prefs.KEY_REAL_DEBRID_KEY, Prefs.KEY_ALL_DEBRID_KEY)

    /** Only restored when this phone can open the folder. */
    val folder = setOf(Prefs.KEY_DOWNLOAD_DIR, Prefs.KEY_DOWNLOAD_DIR_TREE_URI)

    val app: Map<String, SettingType> = buildMap {
        fun add(type: SettingType, vararg keys: String) = keys.forEach { put(it, type) }
        add(
            SettingType.SWITCH,
            Prefs.KEY_CLIPBOARD_GRABBER_ENABLED, Prefs.KEY_APP_ICON_MATCHES_THEME, Prefs.KEY_CUSTOM_THEME_IS_DARK,
            Prefs.KEY_THEME_FOLLOWS_PHONE,
            Prefs.KEY_WIFI_ONLY, Prefs.KEY_SHOW_FILE_PREVIEWS, Prefs.KEY_NERD_MODE, Prefs.KEY_THROTTLE_ONLY_METERED,
            Prefs.KEY_SCHEDULER_ENABLED, Prefs.KEY_BROWSER_SHIELD_ENABLED, Prefs.KEY_BROWSER_BLOCK_SCRIPT_POPUPS,
            Prefs.KEY_BROWSER_ALLOW_ONCE_PROMPT, Prefs.KEY_BROWSER_FORCE_DARK, Prefs.KEY_BROWSER_SEARCH_SUGGESTIONS,
            Prefs.KEY_BROWSER_KEEP_HISTORY,
            Prefs.KEY_PAUSE_ON_METERED_DATA, Prefs.KEY_FREE_NIGHT_DATA_ENABLED, Prefs.KEY_AUTO_RESUME_ON_RECONNECT,
            Prefs.KEY_AUTO_REFRESH_EXPIRED_LINKS, Prefs.KEY_BATTERY_SAVER_ENABLED, Prefs.KEY_SMART_DUPLICATE_DETECTION,
            Prefs.KEY_PREALLOCATE_DISK_SPACE, Prefs.KEY_NATIVE_SAFETY_SCAN_ENABLED, Prefs.KEY_BANDWIDTH_PRIORITY_MODE,
            Prefs.KEY_RESUME_INTERRUPTED_TRANSFERS, Prefs.KEY_TORRENT_STOP_AT_RATIO_ONE,
            Prefs.KEY_TORRENT_STOP_SEED_ON_MOBILE, Prefs.KEY_TORRENT_ENABLE_DHT, Prefs.KEY_TORRENT_ENABLE_PEX,
            Prefs.KEY_TORRENT_ENABLE_LSD, Prefs.KEY_TORRENT_PEER_COUNTRIES, Prefs.KEY_TORRENT_DEFAULT_SEQUENTIAL,
            Prefs.KEY_TORRENT_AUTO_EXPORT_PUBLIC, Prefs.KEY_TORRENT_AUTO_INJECT_TRACKERS,
            Prefs.KEY_TORRENT_SORT_ASCENDING, Prefs.KEY_TORRENT_VLC_TIP_DISMISSED, Prefs.KEY_AUTO_CHECK_APP_UPDATES,
            Prefs.KEY_SHOW_SUPPORT_CARD, Prefs.KEY_SUPPORT_ASKED
        )
        add(
            SettingType.NUMBER,
            Prefs.KEY_MAX_THREADS, Prefs.KEY_MAX_CONCURRENT_TASKS, Prefs.KEY_GLOBAL_SPEED_LIMIT_KBPS,
            Prefs.KEY_SCHEDULER_START_MIN, Prefs.KEY_SCHEDULER_END_MIN, Prefs.KEY_PROXY_PORT, Prefs.KEY_BROWSER_TEXT_ZOOM,
            Prefs.KEY_DAILY_CELLULAR_CAP_MB, Prefs.KEY_PER_TASK_CELLULAR_CAP_MB, Prefs.KEY_FREE_NIGHT_START_MIN,
            Prefs.KEY_FREE_NIGHT_END_MIN, Prefs.KEY_TORRENT_MAX_DL_KBPS, Prefs.KEY_TORRENT_MAX_UL_KBPS
        )
        add(
            SettingType.TEXT,
            I18n.KEY_APP_LANGUAGE, Prefs.KEY_DELETE_ACTION, Prefs.KEY_THEME_STYLE, Prefs.KEY_THEME_LIGHT,
            Prefs.KEY_THEME_DARK, Prefs.KEY_FONT_FAMILY,
            Prefs.KEY_TRANSFER_CARD_SIZE, Prefs.KEY_CUSTOM_THEME_PRIMARY_HEX, Prefs.KEY_DOWNLOAD_DIR,
            Prefs.KEY_DOWNLOAD_DIR_TREE_URI, Prefs.KEY_CATEGORY_FOLDERS, Prefs.KEY_DNS_PROVIDER, Prefs.KEY_PROXY_TYPE, Prefs.KEY_PROXY_HOST,
            Prefs.KEY_PROXY_USERNAME, Prefs.KEY_PROXY_PASSWORD, Prefs.KEY_REAL_DEBRID_KEY, Prefs.KEY_ALL_DEBRID_KEY,
            Prefs.KEY_ADBLOCK_LISTS, Prefs.KEY_BROWSER_POPUP_BLOCK_MODE, Prefs.KEY_BROWSER_SEARCH_ENGINE, Prefs.KEY_TORRENT_ENCRYPTION_MODE,
            Prefs.KEY_TORRENT_PUBLIC_TRACKERS_LIST, Prefs.KEY_TORRENT_SORT_OPTION
        )
        add(
            SettingType.TEXTS, Prefs.KEY_BROWSER_WHITELISTED_HOSTS, Prefs.KEY_BROWSER_TRUSTED_POPUP_HOSTS,
            Prefs.KEY_BROWSER_LITE_HOSTS, Prefs.KEY_BROWSER_GENTLE_HOSTS
        )
    }

    /** Counters, dates and answers that only make sense on the phone they come from. */
    val leftOut = setOf(
        Prefs.KEY_LAST_IGNORED_CLIPBOARD_URL,
        Prefs.KEY_DAILY_CELLULAR_USED_BYTES, Prefs.KEY_DAILY_CELLULAR_DATE_KEY, Prefs.KEY_BATTERY_PROMPT_DISMISSED,
        Prefs.KEY_BATTERY_UNRESTRICTED_CONFIRMED, Prefs.KEY_DATA_UNRESTRICTED_CONFIRMED, Prefs.KEY_OEM_BACKGROUND_ACK,
        Prefs.KEY_TORRENT_TRACKERS_UPDATED_AT, Prefs.KEY_LAST_APP_UPDATE_CHECK_MS, Prefs.KEY_SKIPPED_UPDATE_VERSION_CODE,
        Prefs.KEY_BACKGROUND_ONBOARDING_SHOWN
    )

    val media: Map<String, SettingType> = mapOf(
        "sniffer_enabled" to SettingType.SWITCH,
        "media_buttons" to SettingType.SWITCH,
        "use_ytdlp" to SettingType.SWITCH,
        "use_browser_cookies" to SettingType.SWITCH,
        "auto_update_ytdlp" to SettingType.SWITCH,
        "prefer_h264" to SettingType.SWITCH,
        "quick_download" to SettingType.SWITCH,
        "preferred_quality" to SettingType.NUMBER,
        "segment_connections" to SettingType.NUMBER,
        "ytdlp_channel" to SettingType.TEXT,
        "container" to SettingType.TEXT,
        "subtitle_languages" to SettingType.TEXT,
        "sound_languages" to SettingType.TEXT,
        "subtitle_files" to SettingType.SWITCH,
        "audio_format" to SettingType.TEXT,
        "song_details" to SettingType.SWITCH
    )
}
