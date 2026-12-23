package com.github.damontecres.wholphin.ui.components

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.BitmapImage
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.transformations
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.services.ImageUrlService
import com.github.damontecres.wholphin.ui.CoilTrimTransformation
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.logCoilError
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.nav.OnBackdropHeader
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import kotlin.math.roundToInt

@Composable
fun TitleOrLogo(
    title: String?,
    logoImageUrl: String?,
    showLogo: Boolean,
    modifier: Modifier = Modifier,
    // The logo keeps its own shape within these two limits: a wide logo is stopped by the
    // width, a tall or square one by the height
    logoMaxWidth: Dp = 280.dp,
    logoMaxHeight: Dp = 85.dp,
    // A smaller name when there is no logo, such as beside tabs
    small: Boolean = false,
) {
    OnBackdropHeader {
        var imageError by remember { mutableStateOf(false) }
        // Width to height of the logo, known once it has loaded
        var logoAspect by remember(logoImageUrl) { mutableStateOf<Float?>(null) }
        // Whether the logo is monochrome and how light it is, kept by LogoContrast (ready before
        // the logo is drawn when the prebaker has seen it). A light monochrome logo is inverted
        // when the backdrop behind the header is light (the same switch that turns the header
        // text dark); coloured logos are left alone
        val logoTone = logoImageUrl?.let(LogoContrast::get)
        Box(
            modifier = modifier.heightIn(max = logoMaxHeight),
        ) {
            if (showLogo && logoImageUrl != null && !imageError) {
                val context = LocalContext.current
                val density = LocalDensity.current
                // Empty see-through space around the logo is cut away first, so the size limits
                // apply to the logo itself. The logo is loaded at twice the size of the box, because
                // after trimming a logo with a wide empty border it is stretched to fill the box
                // again; loaded only at the box's size, it would come out blurry
                val logoRequest =
                    remember(logoImageUrl, density) {
                        with(density) {
                            ImageRequest
                                .Builder(context)
                                .data(logoImageUrl)
                                .size(
                                    (logoMaxWidth.toPx() * 2).roundToInt(),
                                    (logoMaxHeight.toPx() * 2).roundToInt(),
                                ).transformations(
                                    CoilTrimTransformation(),
                                    LogoToneTransformation(logoImageUrl),
                                ).build()
                        }
                    }
                AsyncImage(
                    model = logoRequest,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    colorFilter = LogoContrast.filterFor(logoTone, BackdropContrast.headerIsLight),
                    onError = {
                        logCoilError(logoImageUrl, it.result)
                        imageError = true
                    },
                    onSuccess = {
                        val image = it.result.image
                        if (image.width > 0 && image.height > 0) {
                            logoAspect = image.width.toFloat() / image.height
                        }
                        // Usually worked out while loading (LogoToneTransformation). When the logo
                        // came straight from the memory cache, it is worked out here instead
                        if (LogoContrast.get(logoImageUrl) == null) {
                            (image as? BitmapImage)
                                ?.bitmap
                                ?.takeIf { bitmap ->
                                    Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                                        bitmap.config != Bitmap.Config.HARDWARE
                                }?.let(LogoContrast::analyse)
                                ?.also { tone -> LogoContrast.put(logoImageUrl, tone) }
                        }
                    },
                    modifier =
                        logoAspect.let { aspect ->
                            if (aspect != null) {
                                // As wide as the height limit allows, but never past the width limit
                                val width = minOf(logoMaxWidth, logoMaxHeight * aspect)
                                Modifier.size(width, width / aspect)
                            } else {
                                Modifier
                                    .widthIn(max = logoMaxWidth)
                                    .heightIn(max = logoMaxHeight)
                            }
                        },
                )
            } else {
                Title(title, Modifier, small)
            }
        }
    }
}

@Composable
private fun Title(
    title: String?,
    modifier: Modifier = Modifier,
    small: Boolean = false,
) {
    Text(
        text = title ?: "",
        color = MaterialTheme.colorScheme.onSurface,
        style = if (small) MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineMedium,
        fontWeight = if (small) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = if (small) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun TitleOrLogo(
    item: BaseItem?,
    showLogo: Boolean,
    modifier: Modifier = Modifier,
    logoMaxWidth: Dp = 280.dp,
    logoMaxHeight: Dp = 85.dp,
    small: Boolean = false,
) {
    val logoImageUrl = rememberLogoUrl(item)
    TitleOrLogo(
        title = item?.title,
        logoImageUrl = logoImageUrl,
        showLogo = showLogo,
        modifier = modifier,
        logoMaxWidth = logoMaxWidth,
        logoMaxHeight = logoMaxHeight,
        small = small,
    )
}

/** The address of the item's own logo (an episode's or season's series' logo), null when it has none */
fun normalLogoUrl(
    item: BaseItem?,
    imageUrlService: ImageUrlService,
): String? =
    if ((item?.type == BaseItemKind.EPISODE || item?.type == BaseItemKind.SEASON) &&
        item.data.seriesId != null &&
        item.data.parentLogoImageTag != null
    ) {
        imageUrlService.getItemImageUrl(
            itemId = item.data.seriesId!!,
            imageType = ImageType.LOGO,
            tag = item.data.parentLogoImageTag.takeIf { item.data.parentLogoItemId == item.data.seriesId },
        )
    } else if (ImageType.LOGO in item?.data?.imageTags.orEmpty()) {
        imageUrlService.getItemImageUrl(item, ImageType.LOGO)
    } else {
        null
    }

@Composable
fun rememberLogoUrl(item: BaseItem?): String? {
    val imageUrlService = LocalImageUrlService.current
    val normal = remember(item?.id) { normalLogoUrl(item, imageUrlService) }
    // For a title in a script most viewers can't read, no logo is shown until one with readable
    // Latin text has been found among the item's logos
    val needsCheck = remember(item?.id) { LogoLanguage.shouldHideLogo(item) }
    val checked by produceState(if (needsCheck) null else normal, item?.id, normal) {
        value = if (needsCheck && item != null) imageUrlService.readableLogoUrl(item, normal) else normal
    }
    return checked
}

@Composable
fun SimpleTitleOrLogo(
    item: BaseItem?,
    showLogo: Boolean,
    modifier: Modifier = Modifier,
) {
    val logoImageUrl = rememberLogoUrl(item)
    var imageError by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier,
    ) {
        if (showLogo && logoImageUrl != null && !imageError) {
            AsyncImage(
                model = logoImageUrl,
                contentDescription = item?.title,
                contentScale = ContentScale.Fit,
                onError = {
                    logCoilError(logoImageUrl, it.result)
                    imageError = true
                },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Title(item?.title, Modifier)
        }
    }
}
