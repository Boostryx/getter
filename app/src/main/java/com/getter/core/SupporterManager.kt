package com.getter.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.getter.BuildConfig

object SupporterManager {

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
            true
        }.getOrElse {
            Toast.makeText(context, tr("Unable to open Gumroad page"), Toast.LENGTH_SHORT).show()
            false
        }
    }
}
