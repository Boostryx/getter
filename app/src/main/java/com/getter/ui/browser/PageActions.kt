package com.getter.ui.browser

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.coroutineScope
import com.getter.AppActivity
import com.getter.browser.BookmarkUrls
import com.getter.browser.BrowserTab
import com.getter.core.I18n
import com.getter.core.tr
import com.getter.media.MediaHttp
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Google's translation of a page opens as a page of its own; only then does Google get the address. */
internal object PageTranslation {
    fun canTranslate(url: String): Boolean =
        url.startsWith("http", ignoreCase = true) &&
            MediaHttp.hostOf(url)?.endsWith(".translate.goog", ignoreCase = true) != true

    fun addressOf(url: String, languageTag: String): String =
        "https://translate.google.com/translate?sl=auto&tl=${languageFor(languageTag)}&u=${URLEncoder.encode(url, "UTF-8")}"

    /** Google tells only the Chinese scripts and the two kinds of Portuguese apart. */
    internal fun languageFor(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return when (locale.language) {
            "zh" -> if (locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO")) "zh-TW" else "zh-CN"
            "pt" -> if (locale.country == "PT") "pt-PT" else "pt"
            "", "und" -> "en"
            else -> locale.language
        }
    }
}

/** Opens Android's print window, which also saves as a PDF. False when the phone can't print. */
internal fun printPage(context: Context, webView: WebView, title: String): Boolean = runCatching {
    val printer = context.findHostActivity()?.getSystemService(PrintManager::class.java) ?: return false
    val name = title.ifBlank { parseHostName(webView.url.orEmpty()) }.ifBlank { "Getter" }.take(80)
    printer.print(name, webView.createPrintDocumentAdapter(name), PrintAttributes.Builder().build())
    true
}.getOrDefault(false)

internal object HomeScreenPages {
    private const val ICON_PX = 216
    private const val MIN_PICTURE_PX = 48
    private const val ANSWER_WITHIN_MS = 1_500L

    fun canAdd(context: Context): Boolean = runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }.getOrDefault(false)

    private fun idOf(url: String) = "page:" + (BookmarkUrls.normalize(url) ?: url)

    private fun isThere(context: Context, url: String): Boolean = runCatching {
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_PINNED).any { it.id == idOf(url) }
    }.getOrDefault(false)

    /** Some phones have a switch of their own for this, and say nothing when it is off. */
    suspend fun isIgnored(context: Context, url: String, isGetterInFront: () -> Boolean): Boolean {
        delay(ANSWER_WITHIN_MS)
        return isGetterInFront() && !isThere(context, url)
    }

    /** Android asks the user before it adds the page. */
    fun add(context: Context, url: String, title: String, picture: Bitmap?, color: Int): Boolean = runCatching {
        val label = title.ifBlank { parseHostName(url) }.take(40)
        val open = Intent(context, AppActivity::class.java).setAction(AppActivity.ACTION_OPEN_PAGE).setData(Uri.parse(url))
        val page = ShortcutInfoCompat.Builder(context, idOf(url))
            .setShortLabel(label)
            .setIcon(IconCompat.createWithAdaptiveBitmap(iconFor(label, picture, color)))
            .setIntent(open)
            .build()
        ShortcutManagerCompat.requestPinShortcut(context, page, null)
    }.getOrDefault(false)

    /** The site's own picture on white, or the first letter when the picture is too small. */
    private fun iconFor(label: String, picture: Bitmap?, color: Int): Bitmap {
        val icon = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(icon)
        val middle = ICON_PX / 2f
        if (picture != null && picture.width >= MIN_PICTURE_PX) {
            canvas.drawColor(Color.WHITE)
            val half = ICON_PX * 0.22f
            canvas.drawBitmap(picture, null, RectF(middle - half, middle - half, middle + half, middle + half), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawColor(color)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.WHITE
                textSize = ICON_PX * 0.38f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val letter = label.trim().take(1).uppercase()
            canvas.drawText(letter, middle, middle - (paint.ascent() + paint.descent()) / 2f, paint)
        }
        return icon
    }
}

/** What the browser's menu offers for the open page. */
@Composable
internal fun PageActionItems(tab: BrowserTab, currentWebView: () -> WebView?, onOpenPage: (String) -> Unit, onPicked: () -> Unit) {
    if (!tab.url.startsWith("http", ignoreCase = true)) return
    val context = LocalContext.current
    val color = MaterialTheme.colorScheme.primary.toArgb()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    if (PageTranslation.canTranslate(tab.url)) {
        DropdownMenuItem(
            text = { Text(tr("Translate Page (Google)")) },
            leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null) },
            onClick = {
                onPicked()
                onOpenPage(PageTranslation.addressOf(tab.url, I18n.activeLanguage.tag))
            }
        )
    }
    if (!tab.isIncognito && HomeScreenPages.canAdd(context)) {
        DropdownMenuItem(
            text = { Text(tr("Add to Home Screen")) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.AddToHomeScreen, contentDescription = null) },
            onClick = {
                onPicked()
                if (!HomeScreenPages.add(context, tab.url, tab.title, tab.favicon, color)) {
                    Toast.makeText(context, tr("Your home screen doesn't allow this"), Toast.LENGTH_SHORT).show()
                } else {
                    lifecycle.coroutineScope.launch {
                        if (HomeScreenPages.isIgnored(context, tab.url) { lifecycle.currentState == Lifecycle.State.RESUMED }) {
                            Toast.makeText(
                                context, tr("Your phone blocked this. Allow home screen shortcuts for Getter in the phone's settings."), Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        )
    }
    DropdownMenuItem(
        text = { Text(tr("Print or Save as PDF")) },
        leadingIcon = { Icon(Icons.Default.Print, contentDescription = null) },
        onClick = {
            onPicked()
            val page = currentWebView()
            if (page == null || !printPage(context, page, tab.title)) {
                Toast.makeText(context, tr("This phone can't print or save pages"), Toast.LENGTH_SHORT).show()
            }
        }
    )
}
