package com.getter.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.getter.core.SupporterManager
import com.getter.core.tr
import androidx.compose.material.icons.outlined.Feedback
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.getter.core.SupportRequest
import com.getter.core.Supporter
import com.getter.core.SupportersFeed
import com.getter.core.UserPreferencesManager
import kotlinx.coroutines.delay

@Composable
fun SettingsTopSupportCard(
    onOpenDonateDialog: () -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Favorite, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(22.dp))
                Text(
                    text = tr("Support Getter"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f).padding(start = 10.dp)
                )
                IconButton(
                    onClick = {
                        UserPreferencesManager.setShowSupportCard(false)
                        Toast.makeText(context, tr("Hidden. Turn it on again in About & App Updates."), Toast.LENGTH_LONG).show()
                    },
                    modifier = Modifier.offset(x = 12.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = tr("Hide"), tint = scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
            SupportWords()
            SupportButtons(onDonate = onOpenDonateDialog, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

@Composable
private fun SupportWords(textAlign: TextAlign = TextAlign.Start) {
    Text(
        text = tr("I'm a student and build Getter alone in my spare time. It's free and has no ads."),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth()
    )
    Text(
        text = tr("Can't donate? A star on GitHub is free, takes a minute and helps others find Getter."),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = textAlign,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
    )
}

/** The ways to help, one below the other. What costs nothing comes first. */
@Composable
private fun SupportButtons(onDonate: () -> Unit, modifier: Modifier = Modifier, onChosen: () -> Unit = {}) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth()) {
        Button(
            onClick = {
                onChosen()
                SupporterManager.openSourceCodePage(context)
            },
            modifier = Modifier.fillMaxWidth()
        ) { ButtonLabel(Icons.Filled.Star, tr("Star on GitHub")) }
        if (SupporterManager.hasFeedbackFormConfigured()) {
            OutlinedButton(
                onClick = {
                    onChosen()
                    SupporterManager.openFeedbackForm(context)
                },
                modifier = Modifier.fillMaxWidth()
            ) { ButtonLabel(Icons.Outlined.Feedback, tr("Send feedback")) }
        }
        if (SupporterManager.hasGumroadUrlConfigured()) {
            OutlinedButton(
                onClick = {
                    onChosen()
                    onDonate()
                },
                modifier = Modifier.fillMaxWidth()
            ) { ButtonLabel(Icons.Filled.Favorite, tr("Donate")) }
        }
    }
}

@Composable
private fun ButtonLabel(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(modifier = Modifier.width(8.dp))
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Shows once ever, and only when Getter was just opened and nothing else is on the screen. */
@Composable
internal fun SupportRequestWindow(onDownloadsTab: Boolean, onDonate: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    var isOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(onDownloadsTab, lifecycle) {
        if (!onDownloadsTab) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(QUIET_MS)
            // Any other window of the app, or the keyboard's, has the focus then.
            if (window.isWindowFocused && SupportRequest.isDue(context)) {
                SupportRequest.neverAskAgain(context)
                isOpen = true
            }
        }
    }
    if (!isOpen) return
    Dialog(onDismissRequest = { isOpen = false }) {
        val scheme = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surfaceContainerLow,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.widthIn(max = 440.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp)
            ) {
                // On a phone held sideways it would push the buttons out of view.
                if (LocalConfiguration.current.screenHeightDp >= 480) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp).background(scheme.primaryContainer, CircleShape)) {
                        Icon(Icons.Filled.Favorite, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(34.dp))
                    }
                }
                Text(
                    text = tr("Enjoying Getter?"),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(top = 14.dp, bottom = 10.dp)
                )
                SupportWords(TextAlign.Center)
                SupportButtons(onDonate = onDonate, modifier = Modifier.padding(top = 14.dp), onChosen = { isOpen = false })
                TextButton(onClick = { isOpen = false }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(tr("No thanks, don't ask again"), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Time to start something first after opening Getter. */
private const val QUIET_MS = 2_000L

@Composable
fun SupportAndDonateDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val hasGumroadUrl = SupporterManager.hasGumroadUrlConfigured()
    // On a phone in landscape the heart icon pushes the Donate button out of view.
    val shortScreen = LocalConfiguration.current.screenHeightDp < 480

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 540.dp),
        icon = if (shortScreen) null else {
            {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        title = { Text(tr("Support Getter")) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = tr("Getter is free for everyone. If it helps you, a small donation keeps it going. Totally optional!"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr("Gumroad is a trusted, secure site. Pick any amount and pay by card or PayPal in a minute. No account needed."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (hasGumroadUrl) {
                    Button(
                        onClick = { SupporterManager.openGumroadPage(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(tr("Go to Gumroad to Donate"), maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(
                        text = tr("Gumroad support link is not configured in this build yet."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (SupportersFeed.isConfigured()) {
                    RecentSupporters()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Close"))
            }
        }
    )
}

@Composable
private fun RecentSupporters() {
    val context = LocalContext.current
    val supporters by SupportersFeed.supporters.collectAsState()
    val loading by SupportersFeed.loading.collectAsState()
    LaunchedEffect(Unit) { SupportersFeed.refresh(context) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tr("Recent supporters"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            }
        }
        val list = supporters
        when {
            list == null && loading -> Unit
            list == null -> Text(
                text = tr("Couldn't load the supporters list right now."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            list.isEmpty() -> Text(
                text = tr("No supporters yet. You could be the first!"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> list.forEach { supporter -> SupporterRow(supporter) }
        }
    }
}

@Composable
private fun SupporterRow(supporter: Supporter) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = supporter.name ?: tr("Anonymous supporter"),
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = if (supporter.name == null) FontStyle.Italic else FontStyle.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        supporter.day?.let { day ->
            val days = SupportersFeed.daysAgo(day)
            Text(
                text = when (days) {
                    0L -> tr("Today")
                    1L -> tr("Yesterday")
                    else -> tr("{0} days ago", days)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
