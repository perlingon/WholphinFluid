package com.github.damontecres.wholphin.ui.preferences

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.services.PluginStatus
import com.github.damontecres.wholphin.ui.components.MediaInsightsEntryPoint
import dagger.hilt.android.EntryPointAccessors

/** Whether the Media Insights plugin is on the server, and its version. Clicking checks again */
@Composable
fun MediaInsightsStatusPreference(
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val service =
        remember {
            EntryPointAccessors
                .fromApplication(context.applicationContext, MediaInsightsEntryPoint::class.java)
                .mediaInsightsService()
        }
    var status by remember { mutableStateOf<PluginStatus?>(null) }
    var check by remember { mutableStateOf(0) }
    LaunchedEffect(check) {
        status = null
        status = service.pluginStatus()
    }
    val summary =
        when (val st = status) {
            null -> {
                stringResource(R.string.media_insights_status_checking)
            }

            is PluginStatus.Found -> {
                listOfNotNull(
                    stringResource(R.string.media_insights_status_found, st.version ?: "?"),
                    st.state?.takeUnless { it.equals("Active", ignoreCase = true) },
                ).joinToString(" · ")
            }

            PluginStatus.NotFound -> {
                stringResource(R.string.media_insights_status_not_found)
            }

            PluginStatus.Unknown -> {
                stringResource(R.string.media_insights_status_unknown)
            }
        }
    ClickPreference(
        title = stringResource(R.string.media_insights_status),
        onClick = { check++ },
        summary = summary,
        interactionSource = interactionSource,
        modifier = modifier,
    )
}
