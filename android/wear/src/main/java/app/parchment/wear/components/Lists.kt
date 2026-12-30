package app.parchment.wear.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/** The list's stock 4 dp spacing, centred: short screens (a code, a message) sit in the middle of the round face. */
val CenteredItems = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)

/** The list's own default arrangement, for screens that switch between the two. */
val TopItems = Arrangement.spacedBy(4.dp, Alignment.Top)

/** Keeps centred paragraphs inside a small round face, where a full-width line meets the curve. */
val RoundTextInset = 14.dp

/** [transformedHeight] for an item that isn't a surface: it shrinks into the round face at the list's edges, as cards do. */
fun Modifier.transformedItem(scope: TransformingLazyColumnItemScope, spec: TransformationSpec): Modifier =
    transformedHeight(scope, spec).graphicsLayer { with(scope) { with(spec) { applyContainerTransformation(scrollProgress) } } }

/** A line of centred body text in a list: a message, a caption, an empty state. */
@Composable
fun TransformingLazyColumnItemScope.ListText(text: String, spec: TransformationSpec, small: Boolean = false) {
    Text(
        text,
        Modifier.fillMaxWidth().transformedItem(this, spec).padding(horizontal = RoundTextInset),
        style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

/** A stock list header with one title. */
@Composable
fun TransformingLazyColumnItemScope.Header(text: String, spec: TransformationSpec, maxLines: Int = Int.MAX_VALUE) {
    ListHeader(Modifier.fillMaxWidth().headerPadding(this).transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
        Text(text, textAlign = TextAlign.Center, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** The stock list padding a header asks for when it starts or ends the list, so it clears the time text. */
@Composable
fun Modifier.headerPadding(scope: TransformingLazyColumnItemScope): Modifier = with(scope) {
    minimumVerticalContentPadding(top = ListHeaderDefaults.minimumTopListContentPadding, bottom = ListHeaderDefaults.minimumBottomListContentPadding)
}

/** The stock list padding a button asks for when it starts or ends the list, so it clears the time text and the round edge. */
@Composable
fun Modifier.buttonPadding(scope: TransformingLazyColumnItemScope): Modifier = with(scope) {
    minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding)
}

/** A tonal button row with an icon, a label and an optional second line. */
@Composable
fun TransformingLazyColumnItemScope.ActionRow(
    icon: ImageVector,
    label: String,
    detail: String?,
    spec: TransformationSpec,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(icon, contentDescription = null) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = detail?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        label = { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}
