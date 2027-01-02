package com.getter.core

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Getter as the phone's browser. Its entry for plain web links is off until the user asks for it: with it on, Android
 * offers Getter for every link, and Firefox leaves Getter out as a download manager.
 */
object DefaultBrowser {
    private const val ENTRY = "com.getter.WebLink"

    fun isEntry(component: ComponentName?): Boolean = component?.className == ENTRY

    fun isGetter(context: Context): Boolean {
        val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
        val chosen = runCatching { context.packageManager.resolveActivity(link, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
        return chosen?.activityInfo?.packageName == context.packageName
    }

    fun setOffered(context: Context, isOffered: Boolean) {
        val state = if (isOffered) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, ENTRY), state, PackageManager.DONT_KILL_APP
            )
        }
    }

    /** Android's own question, or its settings page for default apps where it has no such question. */
    fun requestIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = context.getSystemService(RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_BROWSER) && !roles.isRoleHeld(RoleManager.ROLE_BROWSER)) {
                return roles.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
            }
        }
        return settingsIntent()
    }

    fun settingsIntent(): Intent = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
}
