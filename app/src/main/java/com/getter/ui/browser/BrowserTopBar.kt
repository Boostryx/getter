package com.getter.ui.browser

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.getter.core.tr

@Composable
private fun BarButton(icon: ImageVector, label: String, size: Dp, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(size)) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
    }
}

/** Back to the rest of Getter. The open pages stay as they are. */
@Composable
internal fun LeaveBrowserButton(size: Dp, onClick: () -> Unit) =
    BarButton(Icons.Default.Close, tr("Leave the browser"), size, onClick = onClick)

@Composable
internal fun PageHistoryButtons(
    size: Dp,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit
) {
    BarButton(Icons.AutoMirrored.Filled.ArrowBack, tr("Back"), size, canGoBack, onBack)
    BarButton(Icons.AutoMirrored.Filled.ArrowForward, tr("Forward"), size, canGoForward, onForward)
    BarButton(Icons.Default.Home, tr("Home"), size, onClick = onHome)
}

@Composable
internal fun BookmarksAndNewTabButtons(size: Dp, onBookmarks: () -> Unit, onNewTab: () -> Unit) {
    BarButton(Icons.Default.Bookmark, tr("Bookmarks"), size, onClick = onBookmarks)
    BarButton(Icons.Default.Add, tr("New Tab"), size, onClick = onNewTab)
}

@Composable
internal fun ShieldButton(size: Dp, isOn: Boolean, blockedCount: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(size)) {
        BadgedBox(
            badge = {
                if (blockedCount > 0) {
                    Badge {
                        Text(if (blockedCount > 99) "99+" else blockedCount.toString(), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        ) {
            Icon(
                imageVector = Icons.Default.Security,
                contentDescription = tr("Adblock Shield"),
                tint = if (isOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
