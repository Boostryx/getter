package com.getter.ui.browser

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import com.getter.core.tr

/** A fullscreen video of a page goes on in a small window over other apps (Android's picture in picture). */
internal object FloatingVideo {
    fun isPossible(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun start(activity: Activity?): Boolean = runCatching {
        activity != null && activity.enterPictureInPictureMode(params(isAutomatic = true))
    }.getOrDefault(false)

    private fun params(isAutomatic: Boolean): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) builder.setAutoEnterEnabled(isAutomatic)
        return builder.build()
    }

    /** Leaving the app with the gesture doesn't always say so beforehand. From Android 12 on, the system takes care of it. */
    fun startWhenLeaving(activity: Activity, isOn: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) runCatching { activity.setPictureInPictureParams(params(isOn)) }
    }
}

/** Keeps a fullscreen video going when Getter is left. Returns whether the small window is there now. */
@Composable
internal fun floatingVideoState(isVideoFullscreen: Boolean): Boolean {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() as? ComponentActivity }
    var isFloating by remember { mutableStateOf(false) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { isFloating = it.isInPictureInPictureMode }
        activity?.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity?.removeOnPictureInPictureModeChangedListener(listener) }
    }
    DisposableEffect(activity, isVideoFullscreen) {
        if (activity == null || !isVideoFullscreen || !FloatingVideo.isPossible(activity)) return@DisposableEffect onDispose { }
        val leaving = Runnable { if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) FloatingVideo.start(activity) }
        activity.addOnUserLeaveHintListener(leaving)
        FloatingVideo.startWhenLeaving(activity, true)
        onDispose {
            activity.removeOnUserLeaveHintListener(leaving)
            FloatingVideo.startWhenLeaving(activity, false)
        }
    }
    return isFloating
}

/** Over a fullscreen video. */
@Composable
internal fun FullscreenVideoButtons(onExit: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val canFloat = remember(context) { FloatingVideo.isPossible(context) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier.padding(12.dp)) {
        if (canFloat) {
            VideoButton(Icons.Default.PictureInPictureAlt, tr("Small video window")) {
                if (!FloatingVideo.start(context.findHostActivity())) {
                    Toast.makeText(context, tr("This phone doesn't allow the small video window"), Toast.LENGTH_SHORT).show()
                }
            }
        }
        VideoButton(Icons.Default.Close, tr("Exit Fullscreen"), onExit)
    }
}

@Composable
private fun VideoButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.clip(CircleShape).background(Color.Black.copy(alpha = 0.55f))) {
        Icon(icon, contentDescription = label, tint = Color.White)
    }
}
