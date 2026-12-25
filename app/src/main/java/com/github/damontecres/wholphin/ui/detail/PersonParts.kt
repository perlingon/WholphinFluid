package com.github.damontecres.wholphin.ui.detail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.github.damontecres.wholphin.R
import com.github.damontecres.wholphin.data.model.BaseItem
import com.github.damontecres.wholphin.data.model.CoStarGroup
import com.github.damontecres.wholphin.data.model.ConnectionPerson
import com.github.damontecres.wholphin.data.model.ConnectionTheme
import com.github.damontecres.wholphin.data.model.DiscoverItem
import com.github.damontecres.wholphin.services.CollectionNames
import com.github.damontecres.wholphin.ui.AspectRatios
import com.github.damontecres.wholphin.ui.Cards
import com.github.damontecres.wholphin.ui.FontAwesome
import com.github.damontecres.wholphin.ui.LocalImageUrlService
import com.github.damontecres.wholphin.ui.cards.DiscoverItemCard
import com.github.damontecres.wholphin.ui.cards.GenreCard
import com.github.damontecres.wholphin.ui.cards.ItemRowTitle
import com.github.damontecres.wholphin.ui.cards.PersonBadge
import com.github.damontecres.wholphin.ui.cards.SeasonCard
import com.github.damontecres.wholphin.ui.components.BasicDialog
import com.github.damontecres.wholphin.ui.detail.series.SeriesEpisodeCard
import com.github.damontecres.wholphin.ui.ifElse
import com.github.damontecres.wholphin.ui.nav.BackdropContrast
import com.github.damontecres.wholphin.ui.theme.FluidLayout
import com.github.damontecres.wholphin.ui.theme.Spacing
import com.github.damontecres.wholphin.ui.tryRequestFocus
import org.jellyfin.sdk.model.api.ImageType
import java.util.UUID
import kotlin.math.absoluteValue

/**
 * Shown instead of a person's photo when there is none: their initials on a muted colour worked
 * out from the name, so the same person always gets the same colour
 */
@Composable
fun PersonPlaceholder(
    name: String?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 24.sp,
) {
    val colors =
        remember(name) {
            val hue = ((name ?: "").hashCode().absoluteValue % 360).toFloat()
            listOf(
                Color.hsv(hue, .28f, .48f),
                Color.hsv(hue, .30f, .28f),
            )
        }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.background(Brush.linearGradient(colors)),
    ) {
        Text(
            text = remember(name) { initials(name) },
            color = Color(0xFFEDECE8),
            fontSize = fontSize,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

/** "Anna Lena Berg" -> "AB", "Cher" -> "C" */
fun initials(name: String?): String {
    val words = name.orEmpty().split(' ', '-').filter { it.firstOrNull()?.isLetter() == true }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words.first().take(1) + words.last().take(1)).uppercase()
    }
}

/** A person's photo, or [PersonPlaceholder] when there is none or it can't be loaded */
@Composable
fun PersonPhoto(
    imageUrl: String?,
    name: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 24.sp,
) {
    var failed by remember(imageUrl) { mutableStateOf(imageUrl == null) }
    Box(modifier = modifier.clip(shape)) {
        if (failed) {
            PersonPlaceholder(name = name, fontSize = fontSize, modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(
                model = imageUrl,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The photo URL of a person by id, at about [height] */
@Composable
fun rememberPersonImageUrl(
    id: UUID?,
    height: Dp,
): String? {
    val imageUrlService = LocalImageUrlService.current
    val px = with(LocalDensity.current) { height.roundToPx() }
    return remember(id, px) {
        id?.let { imageUrlService.getItemImageUrl(itemId = it, imageType = ImageType.PRIMARY, fillHeight = px) }
    }
}

/**
 * A row of cards that act like tabs: nothing is open at first; the card with focus opens a
 * carousel of its films right under the row, and stays open when focus moves on (down into the
 * carousel, or away). While one is open the other cards are smaller and muted. Clicking a card is
 * up to [card], such as opening the person
 */
@Composable
fun <T> ConnectionTabRow(
    title: String,
    entries: List<T>,
    key: (T) -> String,
    // How many films the carousel will hold, for empty cards while they load
    filmCount: (T) -> Int,
    selectedKey: String?,
    onSelect: (String) -> Unit,
    // The chosen card's films once loaded
    films: List<ConnectionFilmCard>?,
    onClickFilm: (Int, ConnectionFilmCard) -> Unit,
    modifier: Modifier = Modifier,
    // The carousel card to put [focusRequester] on, when coming back from a film opened here
    carouselFocusIndex: Int? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },
    // The card to put [focusRequester] on, when coming back from a page a card opened
    cardFocusIndex: Int? = null,
    // Wide cards in the carousel, for episodes
    wideCarousel: Boolean = false,
    // How small the other cards get while one is open
    mutedScale: Float = .88f,
    card: @Composable (index: Int, entry: T, modifier: Modifier) -> Unit,
) {
    if (entries.isEmpty()) return
    val firstFocus = remember { FocusRequester() }
    var lastFocused by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    // The open card moves to the start of the row, close above its films. The wide space after
    // the last card lets the last ones get there too
    val selectedIndex = entries.indexOfFirst { key(it) == selectedKey }
    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) listState.animateScrollToItem(selectedIndex)
    }
    val trailingSpace = LocalConfiguration.current.screenWidthDp.dp * .7f
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.item),
        modifier = modifier,
    ) {
        ItemRowTitle(title)
        LazyRow(
            state = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.card),
            verticalAlignment = Alignment.CenterVertically,
            contentPadding =
                PaddingValues(
                    start = FluidLayout.rowStart(Spacing.card),
                    end = trailingSpace,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                ),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .focusRestorer(firstFocus),
        ) {
            itemsIndexed(entries, key = { _, it -> key(it) }) { index, entry ->
                val entryKey = key(entry)
                var focused by remember { mutableStateOf(false) }
                val muted = selectedKey != null && selectedKey != entryKey && !focused
                val scale by animateFloatAsState(if (muted) mutedScale else 1f, label = "connection_scale")
                val alpha by animateFloatAsState(if (muted) .45f else 1f, label = "connection_alpha")
                card(
                    index,
                    entry,
                    Modifier
                        .ifElse(index == lastFocused, Modifier.focusRequester(firstFocus))
                        .ifElse(index == cardFocusIndex, Modifier.focusRequester(focusRequester))
                        .onFocusChanged {
                            focused = it.hasFocus
                            if (it.hasFocus) {
                                lastFocused = index
                                if (selectedKey != entryKey) onSelect(entryKey)
                            }
                        }.graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        },
                )
            }
        }
        val selected = entries.firstOrNull { key(it) == selectedKey }
        AnimatedVisibility(
            visible = selected != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            // Kept while closing, so the carousel doesn't empty out as it shrinks
            val lastShown = remember { arrayOf<List<ConnectionFilmCard?>>(emptyList()) }
            if (selected != null) {
                lastShown[0] = films ?: List(filmCount(selected).coerceAtLeast(1)) { null }
            }
            FilmCarousel(
                films = lastShown[0],
                onClickFilm = onClickFilm,
                wide = wideCarousel,
                focusIndex = carouselFocusIndex,
                focusRequester = focusRequester,
            )
        }
    }
}

/** Posters in a row, without a headline (it belongs to the row above) */
@Composable
fun FilmCarousel(
    films: List<ConnectionFilmCard?>,
    onClickFilm: (Int, ConnectionFilmCard) -> Unit,
    modifier: Modifier = Modifier,
    focusIndex: Int? = null,
    focusRequester: FocusRequester = remember { FocusRequester() },
    // Episodes: wide cards
    wide: Boolean = false,
) {
    val firstFocus = remember { FocusRequester() }
    LazyRow(
        state = rememberLazyListState(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.card),
        contentPadding =
            PaddingValues(
                start = FluidLayout.rowStart(Spacing.card),
                end = Spacing.card,
                top = Spacing.sm,
                bottom = Spacing.sm,
            ),
        modifier =
            modifier
                .fillMaxWidth()
                .focusRestorer(firstFocus),
    ) {
        itemsIndexed(films) { index, film ->
            val cardModifier =
                Modifier
                    .ifElse(index == 0, Modifier.focusRequester(firstFocus))
                    .ifElse(index == focusIndex, Modifier.focusRequester(focusRequester))
            if (wide) {
                // Episodes as on a series page: picture, "3.  Name", length and rating
                SeriesEpisodeCard(
                    episode = (film as? ConnectionFilmCard.Library)?.item,
                    onClick = { film?.let { onClickFilm(index, it) } },
                    onLongClick = {},
                    modifier = cardModifier,
                )
            } else if (film is ConnectionFilmCard.Discover) {
                // From Seerr: marked when in the library, and openable to request when not
                DiscoverItemCard(
                    item = film.item,
                    onClick = { onClickFilm(index, film) },
                    onLongClick = {},
                    modifier = cardModifier,
                )
            } else {
                val item = (film as? ConnectionFilmCard.Library)?.item
                SeasonCard(
                    item = item,
                    onClick = { film?.let { onClickFilm(index, it) } },
                    onLongClick = {},
                    imageHeight = Cards.height2x3,
                    aspectRatio = item?.aspectRatio ?: AspectRatios.TALL,
                    modifier = cardModifier,
                )
            }
        }
    }
}

/** A film in a connection row's carousel: from the library, or from Seerr */
sealed interface ConnectionFilmCard {
    data class Library(
        val item: BaseItem,
    ) : ConnectionFilmCard

    data class Discover(
        val item: DiscoverItem,
    ) : ConnectionFilmCard
}

/** "Directed by": a pill with the director's photo, name and how many films together */
@Composable
fun DirectorPill(
    director: ConnectionPerson,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val photoSize = 48.dp
    val imageUrl = director.photoUrl ?: rememberPersonImageUrl(director.uuid, photoSize)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = if (selected) .22f else .08f),
                focusedContainerColor = Color.White.copy(alpha = .28f),
                contentColor = Color(0xFFEDECE8),
                focusedContentColor = Color.White,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border =
                    if (selected) {
                        Border(BorderStroke(2.dp, Color(0xFFEDECE8)), shape = CircleShape)
                    } else {
                        Border.None
                    },
                focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = CircleShape),
            ),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(start = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs, end = Spacing.md),
        ) {
            PersonPhoto(
                imageUrl = imageUrl,
                name = director.name,
                shape = CircleShape,
                fontSize = 16.sp,
                modifier = Modifier.size(photoSize),
            )
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.text)) {
                Text(
                    text = director.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        pluralStringResource(
                            R.plurals.person_films_together,
                            director.filmsTogether,
                            director.filmsTogether,
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * A frequent co-star: a round photo, the full name under it (up to two lines), then how many films
 * together
 */
@Composable
fun CoStarCard(
    coStar: ConnectionPerson,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    // Null leaves the count out, such as in a group's dialog where it is the same for all
    filmsTogether: Int? = coStar.filmsTogether,
    // The black badge with the number of titles in the library, shown from 2 up
    showLibraryCount: Boolean = false,
) {
    // Tuning values, kept local so Live Edit picks them up
    val photoSize = 88.dp
    val cardWidth = 120.dp
    val imageUrl = coStar.photoUrl ?: rememberPersonImageUrl(coStar.uuid, photoSize)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.text),
        modifier = modifier.width(cardWidth),
    ) {
        Box(modifier = Modifier.size(photoSize)) {
            Card(
                onClick = onClick,
                onLongClick = onLongClick,
                shape = CardDefaults.shape(CircleShape),
                scale = CardDefaults.scale(focusedScale = 1.1f),
                border =
                    CardDefaults.border(
                        focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = CircleShape),
                    ),
                colors = CardDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.size(photoSize),
            ) {
                PersonPhoto(
                    imageUrl = imageUrl,
                    name = coStar.name,
                    shape = CircleShape,
                    fontSize = 24.sp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (showLibraryCount && coStar.libraryCount >= 2) {
                PersonBadge(
                    background = Color.Black,
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .zIndex(1f),
                ) {
                    Text(
                        text = coStar.libraryCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
        }
        Text(
            text = coStar.name,
            style = MaterialTheme.typography.titleSmall,
            color = BackdropContrast.rowText(),
            textAlign = TextAlign.Center,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xs),
        )
        filmsTogether?.let { count ->
            Text(
                text =
                    pluralStringResource(
                        R.plurals.person_films_together,
                        count,
                        count,
                    ),
                style = MaterialTheme.typography.bodySmall,
                color = BackdropContrast.rowText().copy(alpha = .8f),
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** A collection the person keeps returning in, like on the Collections page, with "3 of 8" under it */
@Composable
fun ThemeCard(
    theme: ConnectionTheme,
    imageUrl: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardWidth = 228.dp
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.text),
        modifier = modifier.width(cardWidth),
    ) {
        GenreCard(
            genreId = theme.uuid,
            name = CollectionNames.shown(theme.name) ?: theme.name,
            imageUrl = imageUrl,
            onClick = onClick,
            onLongClick = onLongClick,
            aspectRatio = AspectRatios.WIDE,
            modifier = Modifier.width(cardWidth),
        )
        Text(
            text = stringResource(R.string.person_theme_count, theme.films, theme.collectionSize),
            style = MaterialTheme.typography.bodySmall,
            color = BackdropContrast.rowText().copy(alpha = .8f),
            maxLines = 1,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

/** The round heart button beside the person's photo */
@Composable
fun FavoriteBubble(
    favorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color(0xFF2C3036),
                focusedContainerColor = Color.White,
                contentColor = if (favorite) Color(0xFFE53935) else Color(0xFFEDECE8),
                focusedContentColor = if (favorite) Color(0xFFE53935) else Color.Black,
            ),
        modifier = modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text = stringResource(R.string.fa_heart),
                fontFamily = FontAwesome,
                fontSize = 16.sp,
            )
        }
    }
}

/**
 * The heading of a group of co-stars: "The Ocean's crew" for a film series or one director,
 * "From Heat and Ronin" for films, else the members' names
 */
@Composable
fun coStarGroupTitle(group: CoStarGroup): String {
    val title = group.title
    val name = title?.name?.takeIf { it.isNotBlank() }
    val titles = title?.titles.orEmpty().filter { it.isNotBlank() }
    val surnames = title?.surnames.orEmpty().filter { it.isNotBlank() }
    return when {
        title?.kind == "series" && name != null -> {
            stringResource(R.string.person_group_series, name)
        }

        title?.kind == "director" && name != null -> {
            stringResource(R.string.person_group_director, name)
        }

        title?.kind == "members" && surnames.isNotEmpty() -> {
            joinNames(surnames)
        }

        titles.isNotEmpty() -> {
            stringResource(R.string.person_group_films, titles.joinToString(stringResource(R.string.person_group_and)))
        }

        // A kind this app doesn't know yet, with a ready name
        name != null && title?.kind != "films" -> {
            name
        }

        // Surnames: "Papa & Bakula"
        else -> {
            joinNames(group.members.map { it.name.trim().substringAfterLast(' ') })
        }
    }
}

/** "A & B", "A, B & C" */
private fun joinNames(names: List<String>): String =
    if (names.size <= 2) names.joinToString(" & ") else names.dropLast(1).joinToString(", ") + " & " + names.last()

/**
 * Co-stars who share exactly the same films with the person, as one pill like a single co-star's,
 * a little wider, with the members' faces overlapping. Clicking it lists the members
 */
@Composable
fun CoStarGroupCard(
    group: CoStarGroup,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // "3 actors · " before the film count; left out for directors
    showMemberCount: Boolean = true,
) {
    // Tuning values, kept local so Live Edit picks them up
    val photoSize = 48.dp
    val step = 28.dp
    val maxTextWidth = 220.dp
    val faces = group.members.take(4)
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.White.copy(alpha = if (selected) .22f else .08f),
                focusedContainerColor = Color.White.copy(alpha = .28f),
                contentColor = Color(0xFFEDECE8),
                focusedContentColor = Color.White,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border =
                    if (selected) {
                        Border(BorderStroke(2.dp, Color(0xFFEDECE8)), shape = CircleShape)
                    } else {
                        Border.None
                    },
                focusedBorder = Border(BorderStroke(2.dp, Color.White), shape = CircleShape),
            ),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.padding(start = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs, end = Spacing.md),
        ) {
            Box(modifier = Modifier.size(height = photoSize, width = photoSize + step * (faces.size - 1).coerceAtLeast(0))) {
                faces.forEachIndexed { index, member ->
                    val url = member.photoUrl ?: rememberPersonImageUrl(member.uuid, photoSize)
                    PersonPhoto(
                        imageUrl = url,
                        name = member.name,
                        shape = CircleShape,
                        fontSize = 14.sp,
                        modifier =
                            Modifier
                                .offset(x = step * index)
                                .zIndex((faces.size - index).toFloat())
                                .size(photoSize)
                                .background(Color(0xFF2C3036), CircleShape)
                                .padding(2.dp),
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.text),
                modifier = Modifier.widthIn(max = maxTextWidth),
            ) {
                Text(
                    text = coStarGroupTitle(group),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        (
                            if (showMemberCount) {
                                pluralStringResource(R.plurals.person_group_members, group.members.size, group.members.size) + " · "
                            } else {
                                ""
                            }
                        ) + pluralStringResource(R.plurals.person_films_together, group.filmsTogether, group.filmsTogether),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The members of a group of co-stars, to pick one and open their page */
@Composable
fun CoStarGroupDialog(
    group: CoStarGroup,
    // The page's own person, shown first; clicking them just closes the dialog
    self: ConnectionPerson?,
    onClickMember: (ConnectionPerson) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    BasicDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier =
                Modifier
                    .widthIn(max = 760.dp)
                    .padding(Spacing.lg),
        ) {
            Text(
                text = coStarGroupTitle(group),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.card),
                contentPadding = PaddingValues(vertical = Spacing.sm),
                modifier = Modifier.focusRestorer(firstFocus),
            ) {
                val people = listOfNotNull(self) + group.members.filter { it.id == null || it.id != self?.id }
                itemsIndexed(people, key = { _, it -> it.id ?: it.name }) { index, member ->
                    CoStarCard(
                        coStar = member,
                        filmsTogether = null,
                        showLibraryCount = true,
                        onClick = { if (member === self) onDismissRequest() else onClickMember(member) },
                        onLongClick = {},
                        modifier = Modifier.ifElse(index == 0, Modifier.focusRequester(firstFocus)),
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { firstFocus.tryRequestFocus() }
}

/**
 * A series the person is only in some episodes of: its poster and title, with how many episodes.
 * Focus shows the episodes under the row; clicking opens the series
 */
@Composable
fun EpisodeGroupCard(
    group: EpisodeGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardWidth = Cards.height2x3 * AspectRatios.TALL
    Column(
        verticalArrangement = Arrangement.spacedBy(Spacing.text),
        modifier = modifier.width(cardWidth),
    ) {
        SeasonCard(
            item = group.series,
            onClick = onClick,
            onLongClick = {},
            imageHeight = Cards.height2x3,
            aspectRatio = AspectRatios.TALL,
        )
        Text(
            text = pluralStringResource(R.plurals.episode_count, group.episodes.size, group.episodes.size),
            style = MaterialTheme.typography.bodySmall,
            color = BackdropContrast.rowText().copy(alpha = .8f),
            maxLines = 1,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}
