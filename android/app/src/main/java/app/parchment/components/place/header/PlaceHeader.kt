package app.parchment.components.place.header

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.Image
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.parchment.R
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.place.card.PlaceCategoryIcon
import app.parchment.components.place.card.cssColor
import app.parchment.components.place.card.placeCategoryColor
import app.parchment.components.ui.shimmer
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.place.OpeningState
import app.parchment.lib.place.describeOpeningStatus
import app.parchment.lib.place.getLogoPhoto
import app.parchment.lib.place.getTimezoneDifference
import app.parchment.lib.place.resolveOpeningStatus
import app.parchment.lib.units.formatDistance
import app.parchment.types.Place
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import java.text.NumberFormat
import java.util.Locale

/** Geometry words a place's type can fall back to, which say nothing about it. */
private val GEOMETRY_TYPES = setOf("Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area", "poi")
private val DESCRIPTION_CLAMP = 128.dp
private val LOGO_SIZE = 48.dp

/** The palette colours the open status is drawn in. */
internal val forest500 = Color(PaletteHue.Forest.shade(500))
internal val forest600 = Color(PaletteHue.Forest.shade(600))
internal val coral500 = Color(PaletteHue.Coral.shade(500))
internal val compass500 = Color(PaletteHue.Compass.shade(500))
private val amber400 = Color(PaletteHue.Amber.shade(400))

/**
 * The web's `PlaceHeader`: category and rating, logo and name, open status, the place's local time when it
 * differs, and the description. [distanceMetres] is set only when the app already knows where the user is.
 */
@Composable
fun PlaceHeader(
    place: Place,
    distanceMetres: Double?,
    metric: Boolean,
    onCategoryClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Room kept clear at the end of the category line and name, for the sheet's controls. */
    trailingInset: Dp = 0.dp,
) {
    val t = rememberTranslate()
    val context = LocalContext.current
    val use24Hour = DateFormat.is24HourFormat(context)
    val name = place.name?.value?.takeIf { it.isNotBlank() }
    val type = place.placeType?.value
    val showType = type != null && type !in GEOMETRY_TYPES
    val displayName = name ?: type.orEmpty()
    val rating = place.ratings?.rating?.value

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if ((showType && name != null) || (name == null && showType) || rating != null) {
            CategoryLine(place, type.takeIf { showType }, rating, place.ratings?.reviewCount?.value, onCategoryClick, Modifier.padding(end = trailingInset))
        }
        Row(
            Modifier.padding(end = trailingInset),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            getLogoPhoto(place)?.let { Logo(it.url) }
            Text(
                displayName,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 28.sp,
                    fontFamily = FontFamily.Serif,
                    lineHeight = 1.05.em,
                    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
        }
        val status = resolveOpeningStatus(place.openingHours?.value, place.timezone)
        if (status != null) {
            val text = describeOpeningStatus(status, t, use24Hour = use24Hour)
            val permanentlyClosed = status.state == OpeningState.PermanentlyClosed
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!permanentlyClosed) StatusDot(if (status.isOpen) forest500 else coral500)
                val secondary = MaterialTheme.colorScheme.onSurfaceVariant
                val trailing = listOfNotNull(
                    text.detail,
                    distanceMetres?.let { t("place.hours.distanceAway", mapOf("distance" to formatDistance(it, metric))) },
                ).joinToString("") { " · $it" }
                Text(
                    buildAnnotatedString {
                        pushStyle(
                            SpanStyle(
                                fontWeight = FontWeight.Medium,
                                color = when {
                                    permanentlyClosed -> secondary
                                    status.isOpen -> forest600
                                    else -> coral500
                                },
                            ),
                        )
                        append(text.text)
                        pop()
                        pushStyle(SpanStyle(color = secondary))
                        append(trailing)
                        pop()
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!permanentlyClosed) {
                getTimezoneDifference(place.timezone, use24Hour = use24Hour)?.let { notice ->
                    Text(
                        t("place.hours.localTimeNotice", mapOf("time" to notice.localTime, "zone" to notice.label)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        place.description?.value?.takeIf { it.isNotBlank() }?.let { Description(it) }
    }
}

@Composable
private fun CategoryLine(place: Place, type: String?, rating: Double?, reviewCount: Double?, onClick: (() -> Unit)?, modifier: Modifier) {
    Row(modifier.heightIn(min = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (type != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
            ) {
                PlaceCategoryIcon(place)
                Text(
                    type,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    color = cssColor(placeCategoryColor(place)),
                )
            }
        }
        if (rating != null) {
            if (type != null) Box(Modifier.size(2.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(painterResource(R.drawable.ic_star), contentDescription = null, tint = amber400, modifier = Modifier.size(12.dp))
                val count = reviewCount?.takeIf { it > 0 }?.let { " · " + NumberFormat.getIntegerInstance().format(it.toLong()) }.orEmpty()
                Text(
                    String.format(Locale.getDefault(), "%.1f", rating * 5) + count,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatusDot(color: Color) {
    Box(
        Modifier
            .size(13.dp)
            .background(color.copy(alpha = 0.18f), CircleShape)
            .padding(3.dp)
            .background(color, CircleShape),
    )
}

/** The brand logo, hidden when it fails to load. */
@Composable
private fun Logo(url: String) {
    val painter = rememberAsyncImagePainter(url)
    val state by painter.state.collectAsState()
    if (state is AsyncImagePainter.State.Error) return
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(LOGO_SIZE)
            .clip(shape)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, shape)
            .background(Color.White),
    ) {
        if (state !is AsyncImagePainter.State.Success) Box(Modifier.fillMaxSize().shimmer())
        AnimatedVisibility(state is AsyncImagePainter.State.Success, enter = fadeIn(tween(200))) {
            Image(painter, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Description(text: String) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    val density = LocalDensity.current
    val clampPx = with(density) { DESCRIPTION_CLAMP.toPx() }
    val fade = MaterialTheme.colorScheme.surfaceContainerLow
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 1.625.em),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            onTextLayout = { if (!expanded) overflows = it.size.height >= clampPx || it.hasVisualOverflow },
            modifier = Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier else Modifier.heightIn(max = DESCRIPTION_CLAMP))
                .then(
                    if (overflows && !expanded) {
                        Modifier.drawWithContent {
                            drawContent()
                            val h = 32.dp.toPx()
                            drawRect(Brush.verticalGradient(listOf(Color.Transparent, fade), startY = size.height - h, endY = size.height))
                        }
                    } else {
                        Modifier
                    },
                ),
        )
        if (overflows) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.clip(RoundedCornerShape(4.dp)).clickable { expanded = !expanded },
            ) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(12.dp).rotate(if (expanded) 180f else 0f),
                )
                Text(
                    stringResource(if (expanded) R.string.place_header_showLess else R.string.place_header_showMore),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
