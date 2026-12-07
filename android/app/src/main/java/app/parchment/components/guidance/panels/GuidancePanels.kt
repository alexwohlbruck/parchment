package app.parchment.components.guidance.panels

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.lib.i18n.rememberTranslate
import kotlinx.coroutines.CancellationException

/**
 * The guidance sheet's panels, switching on shared axis X: deeper panels come in from the end, and panels at depth 0
 * count as one. While [onBack] is set,
 * a predictive back gesture drags the panel back toward the menu and lets go to return there.
 */
@Composable
fun <T> GuidancePanelSwitch(panel: T, depth: (T) -> Int, onBack: (() -> Unit)?, content: @Composable (T) -> Unit) {
    val axis = rememberSharedAxisX()
    val back = remember { Animatable(0f) }
    val goBack by rememberUpdatedState(onBack)
    val pull = with(LocalDensity.current) { 48.dp.toPx() }
    PredictiveBackHandler(enabled = onBack != null) { events ->
        try {
            events.collect { back.snapTo(it.progress) }
            goBack?.invoke()
        } catch (e: CancellationException) {
            back.animateTo(0f)
            throw e
        }
    }
    LaunchedEffect(panel) { back.snapTo(0f) }
    AnimatedContent(
        targetState = panel,
        modifier = Modifier.graphicsLayer {
            translationX = back.value * pull
            alpha = 1f - back.value * 0.4f
        },
        transitionSpec = {
            val spec = axis.between(ahead = depth(targetState) > depth(initialState))
            (spec.targetContentEnter togetherWith spec.initialContentExit).using(SizeTransform(clip = false))
        },
        contentKey = { if (depth(it) == 0) 0 else it },
        label = "guidance-panel",
    ) { content(it) }
}

/** A panel's top: Back to the menu and its title. */
@Composable
fun GuidancePanelHeader(title: String, onBack: () -> Unit) {
    val t = rememberTranslate()
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = t("guidance.menu.back")) }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    }
}

/** One 48 dp row of the guidance menu that opens a panel or a picker, with what it's set to in [value]. */
@Composable
fun GuidanceMenuRow(label: String, leading: @Composable () -> Unit, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) { leading() }
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A menu row led by a Lucide [icon]. */
@Composable
fun GuidanceMenuRow(icon: String, label: String, onClick: () -> Unit) = GuidanceMenuRow(label, { LucideIcon(icon, 20.dp) }, onClick = onClick)
