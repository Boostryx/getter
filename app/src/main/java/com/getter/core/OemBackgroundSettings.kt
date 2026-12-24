package com.getter.core

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import java.util.Locale

/** Phone makers whose own battery manager stops background apps beyond what Android does. */
enum class OemBackgroundFamily(val key: String) {
    XIAOMI("xiaomi"),
    OPPO("oppo"),
    VIVO("vivo"),
    SAMSUNG("samsung"),
    HUAWEI("huawei"),
    TRANSSION("transsion")
}

/** Texts are English source strings; show them through tr(). */
data class OemBackgroundGuide(
    val family: OemBackgroundFamily,
    val title: String,
    val hint: String
)

/**
 * Finds the phone maker's own "allow in background / autostart" screen. These settings have no Android API,
 * so every screen is checked with the package manager before it is opened, and anything that fails falls back
 * to Getter's App info page. Nothing here can throw.
 */
object OemBackgroundSettings {

    private const val MIUI_OP_AUTO_START = 10008

    fun detectFamily(): OemBackgroundFamily? {
        val maker = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.ROOT)
        fun any(vararg names: String) = names.any { maker == it || brand == it }
        return when {
            any("xiaomi", "redmi", "poco") -> OemBackgroundFamily.XIAOMI
            any("oppo", "realme", "oneplus") -> OemBackgroundFamily.OPPO
            any("vivo", "iqoo") -> OemBackgroundFamily.VIVO
            any("samsung") -> OemBackgroundFamily.SAMSUNG
            any("huawei", "honor") -> OemBackgroundFamily.HUAWEI
            any("tecno", "infinix", "itel", "transsion") -> OemBackgroundFamily.TRANSSION
            else -> null
        }
    }

    fun guide(): OemBackgroundGuide? {
        return when (detectFamily() ?: return null) {
            OemBackgroundFamily.XIAOMI -> OemBackgroundGuide(
                OemBackgroundFamily.XIAOMI,
                "Autostart",
                "Xiaomi stops Getter from restarting unless Autostart is on"
            )
            OemBackgroundFamily.OPPO -> OemBackgroundGuide(
                OemBackgroundFamily.OPPO,
                "Auto launch",
                "Allow auto launch and background activity for Getter"
            )
            OemBackgroundFamily.VIVO -> OemBackgroundGuide(
                OemBackgroundFamily.VIVO,
                "Background power",
                "Allow high background power use and auto-start for Getter"
            )
            OemBackgroundFamily.SAMSUNG -> OemBackgroundGuide(
                OemBackgroundFamily.SAMSUNG,
                "Sleeping apps",
                "Keep Getter out of Sleeping and Deep sleeping apps"
            )
            OemBackgroundFamily.HUAWEI -> OemBackgroundGuide(
                OemBackgroundFamily.HUAWEI,
                "App launch",
                "Set Getter to Manage manually and turn on all three options"
            )
            OemBackgroundFamily.TRANSSION -> OemBackgroundGuide(
                OemBackgroundFamily.TRANSSION,
                "Auto-start",
                "Allow Auto-start for Getter in Phone Master"
            )
        }
    }

    /**
     * Xiaomi keeps Autostart in an app op, so it can be read: true or false when known, null when this phone
     * doesn't expose it (every other maker).
     */
    fun autostartAllowed(context: Context): Boolean? {
        if (detectFamily() != OemBackgroundFamily.XIAOMI) return null
        return runCatching {
            val appOps = context.applicationContext.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return null
            val method = AppOpsManager::class.java.getMethod(
                "checkOpNoThrow",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java
            )
            when (method.invoke(appOps, MIUI_OP_AUTO_START, Process.myUid(), context.packageName) as? Int) {
                AppOpsManager.MODE_ALLOWED -> true
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> false
                else -> null
            }
        }.getOrNull()
    }

    private fun ackKey(family: OemBackgroundFamily): String = "${family.key}|${Build.MODEL.orEmpty()}"

    fun isAcknowledged(): Boolean {
        val family = detectFamily() ?: return false
        return UserPreferencesManager.oemBackgroundAck.value == ackKey(family)
    }

    fun setAcknowledged(done: Boolean) {
        val family = detectFamily() ?: return
        UserPreferencesManager.setOemBackgroundAck(if (done) ackKey(family) else "")
    }

    /** True when this phone has a maker setting that still looks off (read when possible, else not confirmed). */
    fun needsAttention(context: Context): Boolean {
        if (guide() == null) return false
        return when (autostartAllowed(context)) {
            true -> false
            false -> true
            null -> !isAcknowledged()
        }
    }

    /** Opens the maker's screen, or Getter's App info page when none of the known screens exists. */
    fun open(context: Context): Boolean {
        val appCtx = context.applicationContext
        val family = detectFamily()
        if (family != null) {
            for (intent in candidates(appCtx, family)) {
                if (!isLaunchable(appCtx, intent)) continue
                val opened = runCatching {
                    appCtx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
                if (opened) return true
            }
        }
        return runCatching {
            appCtx.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${appCtx.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
            true
        }.getOrDefault(false)
    }

    private fun component(pkg: String, cls: String): Intent =
        Intent().setComponent(ComponentName(pkg, cls))

    private fun candidates(context: Context, family: OemBackgroundFamily): List<Intent> {
        val pkg = context.packageName
        return when (family) {
            OemBackgroundFamily.XIAOMI -> listOf(
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
                component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
            )
            OemBackgroundFamily.OPPO -> listOf(
                component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
                component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
                component("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
                component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
                component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity")
            )
            OemBackgroundFamily.VIVO -> listOf(
                component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity")
                    .putExtra("packagename", pkg)
                    .putExtra("tabId", "1"),
                component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
                component("com.vivo.abe", "com.vivo.applicationbehaviorengine.ui.ExcessivePowerManagerActivity"),
                component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
                component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager")
            )
            OemBackgroundFamily.SAMSUNG -> listOf(
                component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
                component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
                component("com.samsung.android.sm_cn", "com.samsung.android.sm.battery.ui.BatteryActivity")
            )
            OemBackgroundFamily.HUAWEI -> listOf(
                component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                component("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
                component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity")
            )
            OemBackgroundFamily.TRANSSION -> listOf(
                component("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity")
            )
        }
    }

    /** The screen exists, is exported and needs no permission Getter lacks. */
    private fun isLaunchable(context: Context, intent: Intent): Boolean {
        return runCatching {
            val pm = context.packageManager
            val flags = if (intent.component != null) 0 else PackageManager.MATCH_DEFAULT_ONLY
            @Suppress("DEPRECATION")
            val info = pm.resolveActivity(intent, flags)?.activityInfo ?: return false
            if (!info.exported || !info.enabled) return false
            val permission = info.permission
            permission == null || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }
}
