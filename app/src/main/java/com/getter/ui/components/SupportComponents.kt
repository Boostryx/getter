package com.getter.ui.components

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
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
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(width = 1.dp, color = MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Support Getter"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = tr("Hey! I'm a solo student building Getter in my spare time. Everything here is free with no ads—if it's been useful to you, any support really helps me keep going."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val context = LocalContext.current
            val hasFeedback = SupporterManager.hasFeedbackFormConfigured()
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = onOpenDonateDialog,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Donate"), maxLines = 1, softWrap = false)
                }
                if (hasFeedback) {
                    OutlinedButton(
                        onClick = { SupporterManager.openFeedbackForm(context) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Feedback,
                            contentDescription = tr("Send feedback"),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            tr("Feedback"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            ) {
                TextButton(
                    onClick = { SupporterManager.openSourceCodePage(context) },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Star on GitHub"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                TextButton(
                    onClick = {
                        UserPreferencesManager.setShowSupportCard(false)
                        Toast.makeText(context, tr("Hidden. Turn it on again in About & App Updates."), Toast.LENGTH_LONG).show()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp)
                ) {
                    Text(tr("Hide"), maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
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
    AlertDialog(
        onDismissRequest = { isOpen = false },
        modifier = Modifier.widthIn(max = 480.dp),
        icon = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(tr("Enjoying Getter?")) },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Getter is free, has no ads and is made by one student. A star on GitHub helps others find it, and a small donation keeps it going."))
                Text(
                    tr("You won't be asked again."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        isOpen = false
                        SupporterManager.openSourceCodePage(context)
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(tr("Star on GitHub"), maxLines = 1)
                }
                if (SupporterManager.hasGumroadUrlConfigured()) {
                    OutlinedButton(
                        onClick = {
                            isOpen = false
                            onDonate()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(tr("Donate"), maxLines = 1) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { isOpen = false }) { Text(tr("No thanks")) } }
    )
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
