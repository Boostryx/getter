package com.getter.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.DefaultBrowser
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.ui.screens.SettingsQuickSwitchRow

@Composable
internal fun BrowserSettings() {
    val context = LocalContext.current
    val keepHistory by UserPreferencesManager.browserKeepHistory.collectAsStateWithLifecycle()
    val allowOncePrompt by UserPreferencesManager.browserAllowOncePrompt.collectAsStateWithLifecycle()
    var isDefault by remember { mutableStateOf(DefaultBrowser.isGetter(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isDefault = DefaultBrowser.isGetter(context) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = DefaultBrowser.isGetter(context)
        if (!isDefault) DefaultBrowser.setOffered(context, false)
    }

    SettingsQuickSwitchRow(
        title = tr("Default Browser"),
        subtitle = tr("Web links from other apps open in Getter's browser"),
        checked = isDefault,
        onCheckedChange = { wanted ->
            runCatching {
                if (wanted) {
                    DefaultBrowser.setOffered(context, true)
                    question.launch(DefaultBrowser.requestIntent(context))
                } else {
                    // Only the user can choose another browser. Without its entry, Getter stops being one.
                    DefaultBrowser.setOffered(context, false)
                    isDefault = false
                }
            }.onFailure { Toast.makeText(context, tr("This phone can't change its default browser here"), Toast.LENGTH_SHORT).show() }
        }
    )
    SettingsDivider()
    SettingsQuickSwitchRow(
        title = tr("Keep Browsing History"),
        subtitle = tr("When off, new pages aren't added to the history"),
        checked = keepHistory,
        onCheckedChange = { UserPreferencesManager.setBrowserKeepHistory(it) }
    )
    SettingsDivider()
    SettingsQuickSwitchRow(
        title = tr("Allow Once Prompt"),
        subtitle = tr("Show a bar in browser tabs when a popup or trap link is blocked, so you can open it once"),
        checked = allowOncePrompt,
        onCheckedChange = { UserPreferencesManager.setBrowserAllowOncePrompt(it) }
    )
}

@Composable
private fun SettingsDivider() =
    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp), color = MaterialTheme.colorScheme.outlineVariant)
