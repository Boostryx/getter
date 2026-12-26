package com.getter.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DataUsage
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.getter.core.BackgroundPermissionsHelper
import com.getter.core.DnsOverHttpsResolver
import com.getter.core.DnsProvider
import com.getter.core.OemBackgroundSettings
import com.getter.core.UserPreferencesManager
import com.getter.core.tr

/** One permission or setting on the first-run checklist. Text is English and is translated with tr(). */
class SetupStep(
    val key: String,
    val title: String,
    val reason: String,
    val icon: ImageVector,
    val isGranted: () -> Boolean,
    /** Asked with Android's own prompt; null for steps that open a settings screen. */
    val runtimePermission: String? = null,
    /** False when Android can't report the state (some phone makers' screens): the user confirms it. */
    val verifiable: Boolean = true,
    val onConfirmed: () -> Unit = {},
    val actionLabel: String = "Allow",
    val open: () -> Unit
)

/**
 * The permissions and settings Getter needs on this device. Background data and the phone maker's
 * screen are listed only when they are actually blocking Getter, so most phones see four steps or fewer.
 */
fun buildFirstRunSetupSteps(context: Context): List<SetupStep> {
    val app = context.applicationContext
    return buildList {
        add(
            SetupStep(
                key = "notifications",
                title = "Notifications",
                reason = "Shows progress and keeps downloads running",
                icon = Icons.Filled.Notifications,
                isGranted = { BackgroundPermissionsHelper.areNotificationsEnabled(app) },
                runtimePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Manifest.permission.POST_NOTIFICATIONS
                } else {
                    null
                },
                open = { BackgroundPermissionsHelper.openNotificationSettings(context) }
            )
        )
        if (BackgroundPermissionsHelper.needsLegacyStoragePermission()) {
            add(
                SetupStep(
                    key = "storage",
                    title = "Storage",
                    reason = "Saves downloads to your Download folder",
                    icon = Icons.Filled.Folder,
                    isGranted = { BackgroundPermissionsHelper.hasLegacyStoragePermission(app) },
                    runtimePermission = Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    open = { BackgroundPermissionsHelper.openAppDetailsSettings(context) }
                )
            )
        }
        add(
            SetupStep(
                key = "battery",
                title = "Battery",
                reason = "Stops Android from pausing downloads",
                icon = Icons.Filled.BatteryChargingFull,
                isGranted = { BackgroundPermissionsHelper.isIgnoringBatteryOptimizations(app) },
                open = { BackgroundPermissionsHelper.openBatteryOptimizationPrompt(context) }
            )
        )
        if (BackgroundPermissionsHelper.requiresExactAlarmPermission()) {
            add(
                SetupStep(
                    key = "exact_alarms",
                    title = "Exact alarms",
                    reason = "Starts scheduled downloads on time",
                    icon = Icons.Filled.Alarm,
                    isGranted = { BackgroundPermissionsHelper.canScheduleExactAlarms(app) },
                    open = { BackgroundPermissionsHelper.openExactAlarmSettings(context) }
                )
            )
        }
        if (!BackgroundPermissionsHelper.hasUnrestrictedDataAccess(app)) {
            add(
                SetupStep(
                    key = "background_data",
                    title = "Background data",
                    reason = "Keeps downloads going with Data Saver on",
                    icon = Icons.Filled.DataUsage,
                    isGranted = { BackgroundPermissionsHelper.hasUnrestrictedDataAccess(app) },
                    open = { BackgroundPermissionsHelper.openUnrestrictedDataPrompt(context) }
                )
            )
        }
        val guide = OemBackgroundSettings.guide()
        if (guide != null && OemBackgroundSettings.needsAttention(app)) {
            add(
                SetupStep(
                    key = "oem",
                    title = guide.title,
                    reason = guide.hint,
                    icon = Icons.Filled.RestartAlt,
                    isGranted = { !OemBackgroundSettings.needsAttention(app) },
                    verifiable = OemBackgroundSettings.autostartAllowed(app) != null,
                    onConfirmed = { OemBackgroundSettings.setAcknowledged(true) },
                    actionLabel = "Open",
                    open = { OemBackgroundSettings.open(context) }
                )
            )
        }
    }
}

/** Says that Getter looks sites up through Cloudflare, with a switch for people who don't want that. */
@Composable
private fun DnsNotice() {
    val provider by UserPreferencesManager.dnsProvider.collectAsStateWithLifecycle()
    val isOn = provider != DnsProvider.SYSTEM
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(10.dp), color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .toggleable(value = isOn, role = Role.Switch) { on ->
                    UserPreferencesManager.setDnsProvider(if (on) DnsProvider.CLOUDFLARE else DnsProvider.SYSTEM)
                    DnsOverHttpsResolver.clearCache()
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Filled.Dns, contentDescription = null, tint = if (isOn) colors.primary else colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
            ) {
                Text(tr("Cloudflare DNS"), style = MaterialTheme.typography.titleSmall)
                Text(
                    tr("Getter asks Cloudflare, encrypted, for the addresses of sites instead of your network. You can change this in Settings."),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Switch(checked = isOn, onCheckedChange = null)
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * First-run checklist. "Allow All" walks through every missing step in order: each one opens Android's
 * prompt or settings screen, and the next one opens when the user comes back with it allowed. Declining
 * a step stops the walk-through, so Getter never loops on a screen the user said no to.
 */
@Composable
fun FirstRunSetupDialog(
    steps: List<SetupStep>,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var autoRun by remember { mutableStateOf(false) }
    var pendingKey by remember { mutableStateOf<String?>(null) }
    var leftAppForPending by remember { mutableStateOf(false) }
    val askedRuntime = remember { mutableStateListOf<String>() }
    val openedKeys = remember { mutableStateListOf<String>() }

    // Read fresh on every recomposition caused by refreshTick.
    val grantedByKey = remember(refreshTick, steps) { steps.associate { it.key to it.isGranted() } }
    fun isDone(step: SetupStep): Boolean = grantedByKey[step.key] == true

    // Set below, once the launcher exists; the launcher's callback needs to reach it.
    var onStepReturned: (String) -> Unit = {}
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        pendingKey?.let { key -> onStepReturned(key) }
    }

    fun request(step: SetupStep) {
        pendingKey = step.key
        leftAppForPending = false
        val permission = step.runtimePermission
        val activity = context.findActivity()
        val canAsk = permission != null && activity != null && (
            step.key !in askedRuntime || activity.shouldShowRequestPermissionRationale(permission)
            )
        if (canAsk) {
            askedRuntime += step.key
            permissionLauncher.launch(permission!!)
        } else {
            // Android won't show its prompt again after two refusals: send the user to the settings screen.
            openedKeys += step.key
            step.open()
        }
    }

    onStepReturned = { key ->
        pendingKey = null
        refreshTick++
        val step = steps.firstOrNull { it.key == key }
        if (autoRun && step != null) {
            val nowGranted = step.isGranted() || !step.verifiable
            val next = if (nowGranted) {
                steps.dropWhile { it.key != key }.drop(1).firstOrNull {
                    !it.isGranted() && (it.verifiable || it.key !in openedKeys)
                }
            } else {
                null
            }
            if (next != null) request(next) else autoRun = false
        }
    }
    val latestOnStepReturned by rememberUpdatedState(onStepReturned)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> if (pendingKey != null) leftAppForPending = true
                Lifecycle.Event.ON_RESUME -> {
                    refreshTick++
                    val key = pendingKey
                    // Settings screens report back here. Runtime prompts report through the launcher.
                    val viaSettings = key != null && key in openedKeys
                    if (key != null && leftAppForPending && viaSettings) latestOnStepReturned(key)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Stays while the window is open, also after it was switched off here.
    val showsDns = remember { UserPreferencesManager.dnsProvider.value == DnsProvider.CLOUDFLARE }

    val readyCount = steps.count { isDone(it) }
    val allDone = readyCount == steps.size
    val colors = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onFinished,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .widthIn(max = 520.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.VerifiedUser,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(text = tr("Set Up Getter"), style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = tr("{0} of {1} ready", readyCount, steps.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (allDone) colors.primary else colors.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                steps.forEach { step ->
                    val done = isDone(step)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (done) 6.dp else 8.dp)
                        ) {
                            Icon(
                                imageVector = step.icon,
                                contentDescription = null,
                                tint = if (done) colors.primary else colors.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = tr(step.title),
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                // Allowed steps need no explanation: one line each keeps the list short.
                                if (!done) {
                                    Text(
                                        text = tr(step.reason),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!done && !step.verifiable && step.key in openedKeys) {
                                    TextButton(
                                        onClick = {
                                            step.onConfirmed()
                                            refreshTick++
                                        },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp)
                                    ) {
                                        Text(tr("I've turned it on"), style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            if (done) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = tr("Allowed"),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                        maxLines = 1
                                    )
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = {
                                        autoRun = false
                                        request(step)
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.heightIn(min = 32.dp)
                                ) {
                                    Text(tr(step.actionLabel), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }
                if (showsDns) DnsNotice()
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (allDone) {
                        onFinished()
                    } else {
                        val first = steps.firstOrNull { !isDone(it) }
                        if (first != null) {
                            autoRun = true
                            request(first)
                        }
                    }
                }
            ) {
                Text(
                    text = if (allDone) tr("Done") else tr("Allow All"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        dismissButton = {
            if (!allDone) {
                TextButton(onClick = onFinished) {
                    Text(text = tr("Not Now"), maxLines = 1, softWrap = false)
                }
            }
        }
    )
}
