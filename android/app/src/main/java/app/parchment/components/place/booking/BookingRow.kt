package app.parchment.components.place.booking

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.R
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.booking.BookingBrand
import coil3.compose.AsyncImage

internal val ROW_SIDE = 16.dp
private val LOGO = 20.dp
private val LOGO_SHAPE = RoundedCornerShape(4.dp)

/** `BookingRow.vue`: a site's logo, its name and a detail line, opening its page in the in-app browser. */
@Composable
fun BookingRow(
    title: String,
    onClick: () -> Unit,
    logo: @Composable () -> Unit,
    detail: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = ROW_SIDE, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { logo() }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let {
                CompositionLocalProvider(
                    LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
                    LocalTextStyle provides MaterialTheme.typography.bodySmall,
                ) { it() }
            }
        }
        trailing?.invoke(this)
        Icon(painterResource(R.drawable.ic_arrow_outward), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

/** `BookingRowSkeleton.vue`: a row's shape while its data loads. */
@Composable
fun BookingRowSkeleton(priced: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = ROW_SIDE, vertical = 6.dp).clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(LOGO).shimmer(LOGO_SHAPE)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(120.dp).height(10.dp).shimmer(RoundedCornerShape(5.dp)))
            Box(Modifier.width(80.dp).height(8.dp).shimmer(RoundedCornerShape(4.dp)))
        }
        if (priced) Box(Modifier.width(44.dp).height(12.dp).shimmer(RoundedCornerShape(6.dp)))
        Spacer(Modifier.width(18.dp))
    }
}

/** `BookingLogo.vue`: the brand's drawn tile, else the server's image, else a letter or symbol tile. */
@Composable
fun BookingLogo(brand: BookingBrand? = null, imageUrl: String? = null, icon: Int? = null, name: String = "", tinted: Boolean = false) {
    val modifier = Modifier.size(LOGO).clip(LOGO_SHAPE)
    when {
        brand != null -> BrandMark(brand, modifier)
        imageUrl != null -> AsyncImage(imageUrl, contentDescription = null, modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest))
        else -> Box(
            modifier.background(if (tinted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (tinted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            else Text(name.take(1).uppercase(), color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun BrandMark(brand: BookingBrand, modifier: Modifier) {
    val foreground = Color(brand.foreground)
    val path = remember(brand.path) { brand.path?.let { PathParser().parsePathString(it).toPath() } }
    Box(
        modifier.background(Color(brand.background)).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, LOGO_SHAPE),
        contentAlignment = Alignment.Center,
    ) {
        when {
            path != null -> Canvas(Modifier.size(LOGO)) { scale(size.width / 20f, pivot = Offset.Zero) { drawPath(path, foreground) } }
            brand.letter != null -> Text(
                brand.letter,
                color = foreground,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.offset(x = if (brand.accent == null) 0.dp else (-1).dp),
            )
        }
        brand.accent?.let { accent ->
            Box(Modifier.align(Alignment.TopStart).offset(13.1.dp, 12.1.dp).size(3.dp).background(Color(accent), CircleShape))
        }
    }
}
