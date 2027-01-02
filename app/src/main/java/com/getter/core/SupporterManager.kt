package com.getter.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.getter.BuildConfig
import java.net.URLEncoder

object SupporterManager {
    const val SOURCE_CODE_URL = "https://github.com/Boostryx/getter"

    fun hasFeedbackFormConfigured(): Boolean = BuildConfig.FEEDBACK_FORM_URL.isNotBlank()

    /**
     * The feedback form link with app version, Android version and phone model added as
     * hidden fields (Tally reads them from the link), so users don't have to type them.
     * Nothing else about the user or device is added.
     */
    fun feedbackFormUrl(
        base: String = BuildConfig.FEEDBACK_FORM_URL.trim(),
        appVersion: String = BuildConfig.VERSION_NAME,
        android: String = Build.VERSION.RELEASE.orEmpty(),
        device: String = deviceName(Build.MANUFACTURER, Build.MODEL)
    ): String {
        if (base.isEmpty()) return ""
        val fields = linkedMapOf(
            "app_version" to appVersion,
            "android" to android,
            "device" to device.take(60)
        ).filterValues { it.isNotBlank() }
        if (fields.isEmpty()) return base
        val fragmentAt = base.indexOf('#')
        val main = if (fragmentAt >= 0) base.substring(0, fragmentAt) else base
        val fragment = if (fragmentAt >= 0) base.substring(fragmentAt) else ""
        val query = fields.entries.joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8").replace("+", "%20") }
        val joiner = when {
            !main.contains('?') -> "?"
            main.endsWith("?") || main.endsWith("&") -> ""
            else -> "&"
        }
        return main + joiner + query + fragment
    }

    /** "vivo 1935" rather than "vivo vivo 1935": many phones already start the model with the brand. */
    fun deviceName(manufacturer: String?, model: String?): String {
        val brand = manufacturer.orEmpty().trim()
        val name = model.orEmpty().trim()
        return when {
            name.isEmpty() -> brand
            brand.isEmpty() || name.startsWith(brand, ignoreCase = true) -> name
            else -> "$brand $name"
        }
    }

    fun openFeedbackForm(context: Context): Boolean {
        val url = feedbackFormUrl()
        if (url.isEmpty()) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            SupportRequest.neverAskAgain(context)
            true
        }.getOrElse {
            Toast.makeText(context, tr("Unable to open the feedback form"), Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openSourceCodePage(context: Context) {
        SupportRequest.neverAskAgain(context)
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_CODE_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, tr("Unable to open browser"), Toast.LENGTH_SHORT).show()
        }
    }

    fun hasGumroadUrlConfigured(): Boolean = BuildConfig.GUMROAD_DONATE_URL.isNotBlank()

    fun openGumroadPage(context: Context): Boolean {
        val url = BuildConfig.GUMROAD_DONATE_URL.trim()
        if (url.isEmpty()) {
            Toast.makeText(
                context,
                tr("Gumroad support link is not configured in this build yet"),
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            SupportRequest.neverAskAgain(context)
            true
        }.getOrElse {
            Toast.makeText(context, tr("Unable to open Gumroad page"), Toast.LENGTH_SHORT).show()
            false
        }
    }
}
