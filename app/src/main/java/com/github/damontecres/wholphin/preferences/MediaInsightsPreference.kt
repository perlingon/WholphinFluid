package com.github.damontecres.wholphin.preferences

import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.ui.nav.Destination
import com.github.damontecres.wholphin.ui.preferences.PreferenceGroup
import com.github.damontecres.wholphin.ui.preferences.PreferenceScreenOption

/** What the app shows from the Media Insights server plugin (see MediaInsightsService) */
object MediaInsightsPreference {
    val Screen =
        AppDestinationPreference<AppPreferences>(
            title = R.string.media_insights,
            destination = Destination.Settings(PreferenceScreenOption.MEDIA_INSIGHTS),
            summary = R.string.media_insights_summary,
        )

    // Whether the plugin is on the server, and its version
    val Status =
        AppClickablePreference<AppPreferences>(
            title = R.string.media_insights_status,
            getter = { },
            setter = { prefs, _ -> prefs },
        )

    val Enabled =
        AppSwitchPreference<AppPreferences>(
            title = R.string.media_insights_use,
            defaultValue = true,
            getter = { !it.mediaInsightsPreferences.disabled },
            setter = { prefs, value -> prefs.updateMediaInsightsPreferences { disabled = !value } },
            summaryOn = R.string.media_insights_use_on,
            summaryOff = R.string.media_insights_use_off,
        )

    private fun show(
        title: Int,
        get: (MediaInsightsPreferences) -> Boolean,
        set: MediaInsightsPreferences.Builder.(Boolean) -> Unit,
    ) = AppSwitchPreference<AppPreferences>(
        title = title,
        defaultValue = true,
        getter = { !get(it.mediaInsightsPreferences) },
        setter = { prefs, value -> prefs.updateMediaInsightsPreferences { set(!value) } },
        summaryOn = R.string.enabled,
        summaryOff = R.string.disabled,
    )

    val Consensus = show(R.string.media_insights_show_consensus, { it.hideConsensus }, { hideConsensus = it })
    val Mood = show(R.string.media_insights_show_mood, { it.hideMood }, { hideMood = it })
    val HeadsUp = show(R.string.media_insights_show_headsup, { it.hideHeadsup }, { hideHeadsup = it })
    val Trivia = show(R.string.media_insights_show_trivia, { it.hideTrivia }, { hideTrivia = it })
    val Awards = show(R.string.media_insights_show_awards, { it.hideAwards }, { hideAwards = it })
    val Renewal = show(R.string.media_insights_show_renewal, { it.hideRenewal }, { hideRenewal = it })
    val Connections = show(R.string.media_insights_show_connections, { it.hideConnections }, { hideConnections = it })
    val CarouselPlots = show(R.string.media_insights_show_carousel_plots, { it.hideCarouselPlots }, { hideCarouselPlots = it })
}

val mediaInsightsPreferences =
    listOf(
        PreferenceGroup(
            title = R.string.media_insights,
            preferences =
                listOf(
                    MediaInsightsPreference.Status,
                    MediaInsightsPreference.Enabled,
                ),
        ),
        PreferenceGroup(
            title = R.string.media_insights_show,
            preferences =
                listOf(
                    MediaInsightsPreference.Consensus,
                    MediaInsightsPreference.Mood,
                    MediaInsightsPreference.HeadsUp,
                    MediaInsightsPreference.Trivia,
                    MediaInsightsPreference.Awards,
                    MediaInsightsPreference.Renewal,
                    MediaInsightsPreference.Connections,
                    MediaInsightsPreference.CarouselPlots,
                ),
        ),
    )
