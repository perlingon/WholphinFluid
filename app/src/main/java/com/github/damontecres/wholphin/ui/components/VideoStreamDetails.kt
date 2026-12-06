package com.github.damontecres.wholphin.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.NonRestartableComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ProvideTextStyle
import androidx.tv.material3.Text
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.ChosenStreams
import com.github.damontecres.wholphin.preferences.AppThemeColors
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.PreviewTvSpec
import com.github.damontecres.wholphin.ui.playback.audioStreamCount
import com.github.damontecres.wholphin.ui.theme.DmSans
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.theme.WholphinTheme
import com.github.damontecres.wholphin.ui.util.StreamFormatting.concatWithSpace
import com.github.damontecres.wholphin.ui.util.StreamFormatting.formatVideoRange
import com.github.damontecres.wholphin.ui.util.StreamFormatting.resolutionString
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import java.util.Locale
import kotlin.math.abs

@Composable
@NonRestartableComposable
fun VideoStreamDetails(
    chosenStreams: ChosenStreams?,
    numberOfVersions: Int,
    modifier: Modifier = Modifier,
) = VideoStreamDetails(
    chosenStreams?.source,
    chosenStreams?.videoStream,
    chosenStreams?.audioStream?.stream,
    chosenStreams?.subtitleStream?.stream,
    numberOfVersions,
    modifier,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoStreamDetails(
    source: MediaSourceInfo?,
    videoStream: MediaStream?,
    audioStream: MediaStream?,
    subtitleStream: MediaStream?,
    numberOfVersions: Int = 0,
    modifier: Modifier = Modifier,
) {
    val resources = LocalResources.current
    // Wraps onto a second line when the labels don't fit
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = modifier,
    ) {
        val video =
            remember(videoStream) {
                videoStream
                    ?.let {
                        val width = it.width
                        val height = it.height
                        val resName =
                            if (width != null && height != null) {
                                resolutionString(
                                    width,
                                    height,
                                    videoStream.isInterlaced,
                                )
                            } else {
                                null
                            }
                        val range =
                            formatVideoRange(
                                resources,
                                it.videoRange,
                                it.videoRangeType,
                                it.videoDoViTitle,
                            )
                        resName.concatWithSpace(range)
                    }
            }
        video?.let {
            StreamLabel(
                text = it,
                count = numberOfVersions,
            )
        }
        videoStream?.codec?.uppercase()?.let {
            StreamLabel(it)
        }
        // The picture's shape, such as 2.39, when it isn't plain 16:9
        val aspect = remember(videoStream) { videoStream?.let { aspectRatioLabel(it.width, it.height) } }
        aspect?.let { StreamLabel(it) }

        // Audio: language code, codec and channels, such as "ENG DD+ 5.1"
        val audioCount = remember(source) { source?.audioStreamCount ?: 0 }
        val audio =
            remember(audioCount, audioStream) {
                if (audioCount == 0 || audioStream == null) {
                    resources.getString(R.string.none)
                } else {
                    listOfNotNull(
                        audioStream.language?.takeIf { it.isNotBlank() && it != "und" }?.uppercase(),
                        shortAudioCodec(audioStream.codec, audioStream.profile),
                        audioStream.channelLayout?.substringBefore('('),
                    ).joinToString(" ")
                }
            }
        StreamLabel(
            text = audio,
            icon = R.string.fa_volume_high,
            modifier = Modifier.widthIn(max = 200.dp),
        )

        // Subtitles: the chosen language and the device's language, then how many more there are,
        // such as "ENG, SWE + 23"
        val subtitleLanguages =
            remember(source) {
                source
                    ?.mediaStreams
                    ?.filter { it.type == MediaStreamType.SUBTITLE }
                    ?.map { it.language?.takeIf { lang -> lang.isNotBlank() && lang != "und" }?.uppercase() }
                    .orEmpty()
            }
        val subtitle =
            remember(subtitleLanguages, subtitleStream) {
                if (subtitleLanguages.isEmpty()) {
                    null
                } else {
                    val deviceLanguage =
                        runCatching { Locale.getDefault().isO3Language.uppercase() }.getOrNull()
                    val chosen = subtitleStream?.language?.uppercase()
                    val shown =
                        listOfNotNull(chosen, deviceLanguage)
                            .plus(subtitleLanguages.filterNotNull())
                            .distinct()
                            .filter { it in subtitleLanguages }
                            .take(2)
                    val more = subtitleLanguages.size - subtitleLanguages.count { it in shown }
                    when {
                        shown.isEmpty() -> subtitleLanguages.size.toString()
                        more > 0 -> shown.joinToString(", ") + " + $more"
                        else -> shown.joinToString(", ")
                    }
                }
            }
        subtitle?.let {
            StreamLabel(
                text = it,
                icon = R.string.fa_closed_captioning,
                modifier = Modifier.widthIn(max = 160.dp),
                // Dimmed while subtitles are off
                disabled = subtitleStream == null,
            )
        }
    }
}

/**
 * The picture's width to height as a short label such as "2.39", or null for a 16:9 (or
 * unknown) picture
 */
private fun aspectRatioLabel(
    width: Int?,
    height: Int?,
): String? {
    if (width == null || height == null || width <= 0 || height <= 0) return null
    val ratio = width.toFloat() / height
    if (abs(ratio - 16f / 9f) < 0.04f) return null
    return String.format(Locale.US, "%.2f", ratio)
}

/** Short codec names for the audio label, such as DD+ for Dolby Digital Plus */
private fun shortAudioCodec(
    codec: String?,
    profile: String?,
): String? =
    when {
        profile?.contains("Atmos", true) == true -> {
            "Atmos"
        }

        profile?.contains("DTS:X", true) == true || profile?.contains("DTS-X", true) == true -> {
            "DTS:X"
        }

        profile?.contains("MA", false) == true && profile.contains("DTS", true) -> {
            "DTS-HD MA"
        }

        profile?.contains("DTS-HD", true) == true -> {
            "DTS-HD"
        }

        else -> {
            when (codec?.lowercase()) {
                null -> null
                "ac3" -> "DD"
                "eac3" -> "DD+"
                "truehd" -> "TrueHD"
                "dca", "dts" -> "DTS"
                else -> codec.uppercase()
            }
        }
    }

@Composable
fun StreamLabel(
    text: String,
    modifier: Modifier = Modifier,
    @StringRes icon: Int? = null,
    count: Int = 0,
    disabled: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier =
            modifier
                .background(
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .5f),
//                    MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(4.dp),
                ).padding(vertical = Spacing.xs, horizontal = Spacing.sm),
    ) {
        ProvideTextStyle(
            TextStyle(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = DmSans,
            ),
        ) {
            if (icon != null) {
                Text(
                    text = stringResource(icon),
                    fontFamily = FontAwesome,
                    modifier = Modifier,
                )
            }
            val string =
                remember(text, disabled, count) {
                    val countToUse = if (disabled) count else count - 1
                    if (countToUse > 0) {
                        "$text (+$countToUse)"
                    } else {
                        text
                    }
                }
            Text(
                text = string,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier,
            )
        }
    }
}

@PreviewTvSpec
@Composable
private fun StreamLabelPreview() {
    WholphinTheme(appThemeColors = AppThemeColors.PURPLE) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier =
                    Modifier
                        .background(MaterialTheme.colorScheme.background)
                        .padding(Spacing.sm),
            ) {
                StreamLabel("1080p")
                StreamLabel("HDR")
                StreamLabel("H264")
                StreamLabel("AC3 5.1", icon = R.string.fa_volume_high, count = 2)

                StreamLabel("PGS", count = 1)
                StreamLabel("PGS", count = 1, disabled = true)
                StreamLabel("PGS", count = 2)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                modifier =
                    Modifier
                        .background(MaterialTheme.colorScheme.background)
                        .padding(Spacing.sm)
                        .fillMaxWidth(.7f),
            ) {
                StreamLabel("1080p")
                StreamLabel("HDR")
                StreamLabel("English Dolby Atmos 5.1", icon = R.string.fa_volume_high, count = 2)
                StreamLabel("English SDH SRT", icon = R.string.fa_closed_captioning, count = 35)
            }
        }
    }
}
