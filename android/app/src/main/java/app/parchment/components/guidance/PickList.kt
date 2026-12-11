package app.parchment.components.guidance

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import kotlin.math.ceil
import kotlin.math.roundToInt

/** A place to pick mid-trip, with the walk it leaves (`PickList`'s item). [icon] is a Maki glyph in [category]'s colour. */
data class PickItem(val id: String, val title: String, val detail: String?, val icon: String, val category: String, val walkSeconds: Double)

private val PICK_LIST_MAX_HEIGHT = 336.dp

/**
 * The web's `PickList`: places with the walk each leaves, while [busy] holds the rest off. [onTouch] hears any touch on
 * the list, which stops an auto-pick.
 */
@Composable
fun PickList(
    items: List<PickItem>,
    loading: Boolean,
    busy: String?,
    empty: String,
    onPick: (PickItem) -> Unit,
    modifier: Modifier = Modifier,
    onTouch: () -> Unit = {},
) {
    val touch by rememberUpdatedState(onTouch)
    val touchable = modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            touch()
        }
    }
    when {
        loading -> Box(touchable.fillMaxWidth().heightIn(min = 96.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        items.isEmpty() -> Text(
            empty,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = touchable.fillMaxWidth().padding(vertical = 32.dp),
        )
        else -> LazyColumn(touchable.fillMaxWidth().heightIn(max = PICK_LIST_MAX_HEIGHT)) {
            items(items, key = { it.id }) { item -> PickRow(item, busy, onPick) }
        }
    }
}

@Composable
private fun PickRow(item: PickItem, busy: String?, onPick: (PickItem) -> Unit) {
    val t = rememberTranslate()
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (busy != null && busy != item.id) 0.5f else 1f)
            .clickable(enabled = busy == null) { onPick(item) }
            .padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ItemIcon(
            icon = item.icon,
            iconPack = IconPack.Maki,
            customColor = palette.colorFor(item.category, LocalDarkTheme.current),
            size = ItemIconSize.Sm,
            variant = ItemIconVariant.Solid,
            shape = ItemIconShape.Circle,
        )
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            item.detail?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        if (busy == item.id) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Column(horizontalAlignment = Alignment.End) {
            val minutes = maxOf(1, (item.walkSeconds / 60).roundToInt())
            Text(t("guidance.pick.minutes", mapOf("n" to minutes.toString())), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
            Text(t("guidance.pick.walk"), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

/**
 * The web's `AutoPickButton`: takes the best pick after [seconds] unless tapped sooner, with a ring running out beside
 * the count. The count holds while the app is in the background and resumes on return.
 */
@Composable
fun AutoPickButton(label: String, seconds: Int, running: Boolean, enabled: Boolean, onFire: () -> Unit, modifier: Modifier = Modifier) {
    val totalMs = seconds * 1000L
    val left = rememberPausingCountdown(running, totalMs, onFire)
    Button(onClick = onFire, enabled = enabled, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (running) {
            Spacer(Modifier.width(12.dp))
            Box(contentAlignment = Alignment.Center) {
                val ink = LocalContentColor.current
                CircularProgressIndicator(
                    progress = { left.toFloat() / totalMs },
                    modifier = Modifier.size(28.dp),
                    color = ink,
                    trackColor = ink.copy(alpha = 0.24f),
                    strokeWidth = 2.dp,
                )
                Text(ceil(left / 1000.0).toInt().toString(), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
            }
        }
    }
}

/** Milliseconds left of [totalMs], counting only while the app is on screen; [onFire] once at zero. */
@Composable
private fun rememberPausingCountdown(running: Boolean, totalMs: Long, onFire: () -> Unit): Long {
    val fire by rememberUpdatedState(onFire)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var left by remember { mutableLongStateOf(totalMs) }
    LaunchedEffect(running, totalMs) {
        left = totalMs
        if (!running) return@LaunchedEffect
        var fired = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = SystemClock.uptimeMillis()
            while (left > 0) {
                withFrameMillis { }
                val now = SystemClock.uptimeMillis()
                left = (left - (now - last)).coerceAtLeast(0)
                last = now
            }
            if (!fired) {
                fired = true
                fire()
            }
        }
    }
    return left
}
