package com.getter.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.getter.core.DownloadManagerCore
import com.getter.core.UserPreferencesManager
import com.getter.core.tr
import com.getter.search.SearchFile
import com.getter.search.encodeQuery
import com.getter.ui.screens.SearchActions
import com.getter.ui.screens.SearchScreen

/** The Search tab, connected to the downloads, the video quality picker and the browser. */
@Composable
internal fun SearchTab(
    onReviewDownload: (PreFlightRequest) -> Unit,
    onChooseVideoQuality: (String) -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val context = LocalContext.current

    fun startDownload(file: SearchFile): Boolean {
        val alreadyThere = UserPreferencesManager.smartDuplicateDetection.value &&
            DownloadManagerCore.findExistingDuplicate(url = file.url, fileNameHint = file.fileName) != null
        if (alreadyThere) {
            onReviewDownload(PreFlightRequest(url = file.url, suggestedName = file.fileName, initialNameIsUserProvided = true))
            return false
        }
        DownloadManagerCore.enqueueDownload(
            url = file.url,
            customTitle = file.fileName,
            thumbnailUrl = file.imageUrl,
            nameChosenByUser = true,
            context = context
        )
        Toast.makeText(context, tr("Download started"), Toast.LENGTH_SHORT).show()
        return true
    }

    SearchScreen(
        SearchActions(
            download = ::startDownload,
            chooseVideoQuality = onChooseVideoQuality,
            openPage = onOpenUrl,
            searchWeb = { query ->
                onOpenUrl(UserPreferencesManager.browserSearchEngine.value.searchUrlPrefix + encodeQuery(query))
            }
        )
    )
}
