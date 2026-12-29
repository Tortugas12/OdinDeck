package dev.odindeck.launcher.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.delay

private const val REFRESH_SETTLE_MS = 500L

/**
 * Pull-to-refresh that shows its spinner only for refreshes the user pulled for. Background syncs,
 * paging, and searches also set [isLoading], and must not drop a spinner over the content.
 *
 * The short settle delay covers the gap between [onRefresh] and [isLoading] turning true, and
 * clears the spinner when a refresh has nothing to do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UserPullToRefreshBox(
    isLoading: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var isUserRefresh by remember { mutableStateOf(false) }
    LaunchedEffect(isUserRefresh, isLoading) {
        if (isUserRefresh && !isLoading) {
            delay(REFRESH_SETTLE_MS)
            isUserRefresh = false
        }
    }
    PullToRefreshBox(
        isRefreshing = isUserRefresh,
        onRefresh = {
            isUserRefresh = true
            onRefresh()
        },
        modifier = modifier,
        content = content,
    )
}
