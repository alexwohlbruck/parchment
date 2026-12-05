package app.parchment.components.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.stores.ServerStatus

private val CONNECTED = Color(0xFF34A853)

@Composable
fun ServerStatusLabel(status: ServerStatus?, modifier: Modifier = Modifier) {
    val (text, dot) = when (status) {
        null, ServerStatus.Checking -> stringResource(R.string.server_checking) to null
        is ServerStatus.Reachable -> stringResource(R.string.server_connected) to CONNECTED
        ServerStatus.Unreachable -> stringResource(R.string.server_unreachable) to MaterialTheme.colorScheme.error
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (dot != null) Box(Modifier.size(8.dp).background(dot, CircleShape))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
