package com.github.damontecres.wholphin.ui.detail.discover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.github.damontecres.wholphin.data.model.SeerrItemType
import com.github.damontecres.wholphin.ui.cards.ItemCardImage
import com.github.damontecres.wholphin.ui.cards.ItemCardImageType
import com.github.damontecres.wholphin.ui.components.GenreText
import com.github.damontecres.wholphin.ui.components.HeaderUtils
import com.github.damontecres.wholphin.ui.components.QuickDetailsText
import com.github.damontecres.wholphin.ui.components.TitleOrLogo
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import kotlinx.coroutines.launch

/** At most this many backdrops on a Discover page, as thumbnails and in the slideshow */
const val MAX_DISCOVER_BACKDROPS = 5

/** The text about a Discover title: on the front page and on the slideshow's first slide */
data class DiscoverText(
    val title: String?,
    val logoUrl: String?,
    // Year, runtime or seasons, age rating and the ratings, as one dotted line
    val details: AnnotatedString?,
    val genres: List<String>,
    val tagline: String?,
    val plot: String?,
)

/**
 * The front page of a Discover movie or series page: the title, the details line, the genres and
 * the plot on the left, with the buttons and the backdrop thumbnails under them, and the poster on
 * the right. Clicking the plot opens the slideshow on the full text; clicking a thumbnail opens it
 * on that picture
 *
 * @param buttons the buttons, given the modifier to use
 * @param onOpenSlide opens the slideshow on a slide: 0 is the text, 1 and up the backdrops
 */
@Composable
fun DiscoverFrontPage(
    type: SeerrItemType,
    text: DiscoverText,
    showLogo: Boolean,
    posterUrl: String?,
    backdropUrls: List<String>,
    buttons: @Composable (Modifier) -> Unit,
    onOpenSlide: (Int) -> Unit,
    onFocusChanged: (FocusState) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Tuning values, kept local so Live Edit picks them up
    val posterWidth = 224.dp
    val posterHeight = 336.dp
    val thumbnailWidth = 104.dp
    val plotLines = 4
    // Lines stay short enough to read comfortably
    val textMaxWidth = 560.dp
    val shape = RoundedCornerShape(8.dp)

    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.xl),
        modifier = modifier,
    ) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .widthIn(max = textMaxWidth),
        ) {
            TitleOrLogo(
                title = text.title,
                logoImageUrl = text.logoUrl,
                showLogo = showLogo,
                logoMaxWidth = HeaderUtils.detailLogoMaxWidth,
                logoMaxHeight = HeaderUtils.detailLogoMaxHeight,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.sm))
            QuickDetailsText(text.details)
            if (text.genres.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.xs))
                GenreText(text.genres, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            text.plot?.let { plot ->
                Spacer(Modifier.height(Spacing.md))
                // Four lines; focus shows it can be clicked to read it all
                Surface(
                    onClick = { onOpenSlide(0) },
                    shape = ClickableSurfaceDefaults.shape(shape),
                    colors =
                        ClickableSurfaceDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                            focusedContentColor = MaterialTheme.colorScheme.surface,
                        ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    // The text, not its focus background, lines up with the title
                    modifier =
                        Modifier
                            .offset(x = -Spacing.sm)
                            .onFocusChanged(onFocusChanged),
                ) {
                    Text(
                        text = plot,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = plotLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    )
                }
            }
            Spacer(Modifier.height(Spacing.md))
            buttons(Modifier.fillMaxWidth())
            if (backdropUrls.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    backdropUrls.take(MAX_DISCOVER_BACKDROPS).forEachIndexed { index, url ->
                        Surface(
                            onClick = { onOpenSlide(index + 1) },
                            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
                            colors =
                                ClickableSurfaceDefaults.colors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                            border =
                                ClickableSurfaceDefaults.border(
                                    focusedBorder =
                                        Border(
                                            border =
                                                BorderStroke(
                                                    2.dp,
                                                    MaterialTheme.colorScheme.onSurface,
                                                ),
                                            inset = (-2).dp,
                                        ),
                                ),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
                            modifier =
                                Modifier
                                    .width(thumbnailWidth)
                                    .aspectRatio(16f / 9f)
                                    .onFocusChanged(onFocusChanged),
                        ) {
                            AsyncImage(
                                model = url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        ItemCardImage(
            type = ItemCardImageType.from(type),
            imageUrl = posterUrl,
            name = text.title,
            showOverlay = false,
            favorite = false,
            watched = false,
            unwatchedCount = -1,
            watchedPercent = null,
            numberOfVersions = -1,
            contentScale = ContentScale.Crop,
            modifier =
                Modifier
                    .size(posterWidth, posterHeight)
                    .clip(shape),
        )
    }
}

/**
 * The slideshow over a Discover page: the full text (with the tagline) first, then the backdrops.
 * Left and right move between the slides, up and down scroll a long text, back closes it
 */
@Composable
fun DiscoverSlideshow(
    text: DiscoverText,
    backdropUrls: List<String>,
    startSlide: Int,
    onDismissRequest: () -> Unit,
) {
    val images = backdropUrls.take(MAX_DISCOVER_BACKDROPS)
    val slideCount = 1 + images.size
    var slide by remember { mutableIntStateOf(startSlide.coerceIn(0, slideCount - 1)) }
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val textScroll = rememberScrollState()
    // Tuning values, kept local so Live Edit picks them up
    val textWidth = 600.dp
    val imageWidthFraction = 0.8f
    val scrollStep = 120f

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.9f))
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft -> {
                                if (slide > 0) slide--
                                true
                            }

                            Key.DirectionRight -> {
                                if (slide < slideCount - 1) slide++
                                true
                            }

                            Key.DirectionUp, Key.DirectionDown -> {
                                if (slide == 0) {
                                    val by = if (event.key == Key.DirectionUp) -scrollStep else scrollStep
                                    scope.launch { textScroll.animateScrollBy(by) }
                                }
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }.focusable(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (slide == 0) {
                        DiscoverTextSlide(
                            text = text,
                            scrollState = textScroll,
                            modifier = Modifier.width(textWidth),
                        )
                    } else {
                        AsyncImage(
                            model = images[slide - 1],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier =
                                Modifier
                                    .fillMaxWidth(imageWidthFraction)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        // Arrows on the pictures only, not on the text; see-through, just the arrow
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg),
                        ) {
                            SlideArrow(
                                left = true,
                                enabled = slide > 0,
                            )
                            Spacer(Modifier.weight(1f))
                            SlideArrow(
                                left = false,
                                enabled = slide < slideCount - 1,
                            )
                        }
                    }
                }
                if (slideCount > 1) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(slideCount) { index ->
                            Box(
                                modifier =
                                    Modifier
                                        .height(8.dp)
                                        .width(if (index == slide) 22.dp else 8.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (index == slide) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                                            },
                                        ),
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { focusRequester.tryRequestFocus() }
}

/** The slideshow's first slide: title, details, genres, tagline and the full plot */
@Composable
private fun DiscoverTextSlide(
    text: DiscoverText,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    // Room for the dots under it
    val maxHeight = 440.dp
    Column(
        modifier =
            modifier
                .heightIn(max = maxHeight)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .verticalScroll(scrollState)
                .padding(horizontal = Spacing.xl, vertical = Spacing.xl),
    ) {
        text.title?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xs))
        }
        QuickDetailsText(text.details)
        if (text.genres.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.xs))
            GenreText(text.genres, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        text.tagline?.let {
            Spacer(Modifier.height(Spacing.md))
            Text(
                text = it,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Normal,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        text.plot?.let {
            Spacer(Modifier.height(Spacing.sm))
            Text(
                text = it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SlideArrow(
    left: Boolean,
    enabled: Boolean,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(44.dp),
    ) {
        Icon(
            imageVector = if (left) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(32.dp),
        )
    }
}
