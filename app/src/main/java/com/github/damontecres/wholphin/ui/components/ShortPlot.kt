package com.github.damontecres.wholphin.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.MediaInsightsService
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.model.api.BaseItemKind

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaInsightsEntryPoint {
    fun mediaInsightsService(): MediaInsightsService
}

/**
 * The plot to show for [item] in a header: the short plot from Media Insights when it has one,
 * else Jellyfin's overview. Only movies and series; for anything else it is the overview.
 *
 * While the insights are being fetched it is null, so the overview doesn't flash before the
 * short plot replaces it.
 */
@Composable
fun rememberShortPlot(item: BaseItem?): String? {
    val overview = item?.data?.overview
    val usesInsights = item?.type == BaseItemKind.MOVIE || item?.type == BaseItemKind.SERIES
    if (item == null || !usesInsights) return overview
    val context = LocalContext.current
    val service =
        EntryPointAccessors
            .fromApplication(context.applicationContext, MediaInsightsEntryPoint::class.java)
            .mediaInsightsService()
    val cached = service.isCached(item.id)
    val plot by produceState(
        initialValue = if (cached) service.peek(item.id)?.plotShort ?: overview else null,
        item.id,
        overview,
    ) {
        if (!service.isCached(item.id)) {
            // Waits a moment, so moving quickly through a row doesn't ask for every title passed
            delay(150)
            value = withTimeoutOrNull(1_500) { service.get(item.id) }?.plotShort ?: overview
        }
    }
    return plot
}
