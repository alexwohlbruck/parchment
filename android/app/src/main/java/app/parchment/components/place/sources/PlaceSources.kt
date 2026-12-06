package app.parchment.components.place.sources

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.R
import app.parchment.lib.safeHref
import app.parchment.types.SourceReference

/** Sources with a name, once each by id, in the order the server gave them. */
fun namedSources(sources: List<SourceReference>): List<SourceReference> =
    sources.filter { it.name.isNotBlank() }.distinctBy { it.id.ifEmpty { it.name.trim() } }

/** The web's `PlaceSources`: "Data from A, B and C", each name a link when it has a safe URL. */
@Composable
fun PlaceSources(sources: List<SourceReference>, openUrl: (String) -> Unit, modifier: Modifier = Modifier) {
    val named = namedSources(sources)
    if (named.isEmpty()) return
    val and = stringResource(R.string.place_sources_and)
    val template = stringResource(R.string.place_sources_dataFrom, "\u0000")
    val (before, after) = template.split('\u0000').let { it[0] to it.getOrElse(1) { "" } }
    val text = buildAnnotatedString {
        append(before)
        named.forEachIndexed { index, source ->
            if (index > 0) append(if (index == named.lastIndex) " $and " else ", ")
            val url = safeHref(source.url)
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                if (url != null) {
                    withLink(LinkAnnotation.Clickable(url) { openUrl(url) }) { append(source.name.trim()) }
                } else {
                    append(source.name.trim())
                }
            }
        }
        append(after)
    }
    Text(
        text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            .padding(12.dp),
    )
}
