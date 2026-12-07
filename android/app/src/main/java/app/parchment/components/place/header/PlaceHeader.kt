package app.parchment.components.place.header

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.lib.transit.StationLine
import app.parchment.types.Coordinates

import androidx.compose.animation.animateContentSize
import app.parchment.components.ui.rememberChevronRotation
import app.parchment.components.place.LocalPlaceTransition
import app.parchment.components.place.placeTitle
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.withStyle
import app.parchment.components.place.reviews.StarRating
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.shimmer
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.i18n.rememberTranslate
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
private val LOGO_SIZE = 32.dp
private val NAME_LINE = 32.dp
private val NAME_GAP = 4.dp
private val LINE_GAP = 2.dp

/** Centres the element on the name's first line, letting it overhang the row rather than pad it. */
private fun Modifier.onFirstLine() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val height = NAME_LINE.roundToPx()
    layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2) }
}

/** The palette colours the open status is drawn in. */
internal val forest500 = Color(PaletteHue.Forest.shade(500))
internal val forest600 = Color(PaletteHue.Forest.shade(600))
internal val coral500 = Color(PaletteHue.Coral.shade(500))
internal val compass500 = Color(PaletteHue.Compass.shade(500))

/**
 * The place's header as Google Maps' place sheet lays it out: the name with [trailing] (the sheet's controls)
 * level with it, the rating, the category and distance, the open status, the place's local time when it differs,
 * and the description. [distanceMetres] is set only when the app already knows where the user is.
 */
@Composable
fun PlaceHeader(
    place: Place,
    distanceMetres: Double?,
    metric: Boolean,
    onCategoryClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    stationLines: List<StationLine> = emptyList(),
    stationAt: Coordinates? = null,
    trailing: @Composable () -> Unit = {},
) {
    val t = rememberTranslate()
    val context = LocalContext.current
    val use24Hour = DateFormat.is24HourFormat(context)
    val name = place.name?.value?.takeIf { it.isNotBlank() }
    val type = place.placeType?.value?.takeIf { it !in GEOMETRY_TYPES }
    val rating = place.ratings?.rating?.value
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant

    Column(modifier, verticalArrangement = Arrangement.spacedBy(LINE_GAP)) {
        Row(Modifier.padding(bottom = NAME_GAP - LINE_GAP), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            getLogoPhoto(place)?.let { Box(Modifier.onFirstLine()) { Logo(it.url) } }
            Text(
                name ?: type.orEmpty(),
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).placeTitle(LocalPlaceTransition.current).semantics { heading() },
            )
            Box(Modifier.onFirstLine()) { trailing() }
        }
        if (stationLines.isNotEmpty()) StationLineBullets(stationLines, stationAt)
        if (rating != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(String.format(Locale.getDefault(), "%.1f", rating * 5), style = MaterialTheme.typography.bodyMedium)
                StarRating(rating)
                place.ratings?.reviewCount?.value?.takeIf { it > 0 }?.let {
                    Text("(${NumberFormat.getIntegerInstance().format(it.toLong())})", style = MaterialTheme.typography.bodyMedium, color = secondary)
                }
            }
        }
        val distance = distanceMetres?.let { formatDistance(it, metric) }
        val categoryLine = listOfNotNull(type?.takeIf { name != null }, distance)
        if (categoryLine.isNotEmpty()) {
            Text(
                categoryLine.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = secondary,
                modifier = if (onCategoryClick != null && type != null && name != null) Modifier.clickable(role = Role.Button, onClick = onCategoryClick) else Modifier,
            )
        }
        val status = resolveOpeningStatus(place.openingHours?.value, place.timezone)
        if (status != null) {
            val text = describeOpeningStatus(status, t, use24Hour = use24Hour)
            val permanentlyClosed = status.state == OpeningState.PermanentlyClosed
            Text(
                buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Medium,
                            color = when {
                                permanentlyClosed -> secondary
                                status.isOpen -> forest600
                                else -> coral500
                            },
                        ),
                    ) { append(text.text) }
                    text.detail?.let { withStyle(SpanStyle(color = secondary)) { append(" · $it") } }
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!permanentlyClosed) {
                getTimezoneDifference(place.timezone, use24Hour = use24Hour)?.let { notice ->
                    Text(
                        t("place.hours.localTimeNotice", mapOf("time" to notice.localTime, "zone" to notice.label)),
                        style = MaterialTheme.typography.bodySmall,
                        color = secondary,
                    )
                }
            }
        }
        place.description?.value?.takeIf { it.isNotBlank() }?.let { Description(it, Modifier.padding(top = 8.dp - LINE_GAP)) }
    }
}

/** The brand logo, hidden when it fails to load. */
@Composable
private fun Logo(url: String) {
    val painter = rememberAsyncImagePainter(url)
    val state by painter.state.collectAsState()
    if (state is AsyncImagePainter.State.Error) return
    val shape = MaterialTheme.shapes.small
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

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Description(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    val density = LocalDensity.current
    val clampPx = with(density) { DESCRIPTION_CLAMP.toPx() }
    val fade = MaterialTheme.colorScheme.surfaceContainerLow
    Column(modifier) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            onTextLayout = { if (!expanded) overflows = it.size.height >= clampPx || it.hasVisualOverflow },
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())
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
            // The chevron lines up with the description's leading edge rather than the button's padding.
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(end = 12.dp),
                modifier = Modifier.offset(x = (-4).dp),
            ) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize).rotate(rememberChevronRotation(expanded)),
                )
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(if (expanded) R.string.place__header__showLess else R.string.place__header__showMore))
            }
        }
    }
}

/** Desaturates what it draws, for a line that isn't running. */
private val dimmed = Paint().apply {
    alpha = 0.4f
    colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.5f) })
}

/**
 * The station's own lines under its name, in bullet order (`PlaceHeader.vue`); a line with no run on the board is
 * dimmed and says it isn't running. Tapping a line waits for the line page (15c).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StationLineBullets(lines: List<StationLine>, at: Coordinates?) {
    val t = rememberTranslate()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { line ->
            val name = line.route.longName?.ifEmpty { null } ?: line.route.shortName.orEmpty()
            val title = when {
                line.inService -> name
                name.isNotEmpty() -> t("place.transit.notInServiceNamed", mapOf("name" to name))
                else -> t("place.transit.notInService")
            }
            StationRouteBullet(
                line.route,
                at,
                title = title,
                modifier = if (line.inService) Modifier else Modifier.drawWithContent {
                    drawIntoCanvas { canvas ->
                        canvas.saveLayer(Rect(Offset.Zero, size), dimmed)
                        drawContent()
                        canvas.restore()
                    }
                },
            )
        }
    }
}
