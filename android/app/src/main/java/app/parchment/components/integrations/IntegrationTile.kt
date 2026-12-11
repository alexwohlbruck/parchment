package app.parchment.components.integrations

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.types.IntegrationDefinition
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter

/** The integration's initial on its colour, standing in for the web's brand glyphs. */
@Composable
fun IntegrationTile(integration: IntegrationDefinition, size: Dp = 40.dp) {
    val color = integration.color?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: MaterialTheme.colorScheme.primary
    val server by LocalAppContainer.current.serverStore.selected.collectAsStateWithLifecycle()
    val painter = rememberAsyncImagePainter(integration.iconUrl(server))
    val state by painter.state.collectAsStateWithLifecycle()
    Box(Modifier.size(size).background(color, RoundedCornerShape(size * 0.28f)), contentAlignment = Alignment.Center) {
        if (state is AsyncImagePainter.State.Success) {
            Image(painter, contentDescription = null, colorFilter = ColorFilter.tint(Color.White), modifier = Modifier.padding(size * 0.22f).fillMaxSize())
        } else {
            Text(integration.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.45f).sp)
        }
    }
}
