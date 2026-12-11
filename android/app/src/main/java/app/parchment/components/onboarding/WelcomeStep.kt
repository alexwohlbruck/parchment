package app.parchment.components.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.t

private val HIGHLIGHTS = listOf("privacy" to R.drawable.ic_lock, "sustainability" to R.drawable.ic_eco, "community" to R.drawable.ic_group)

/** `WelcomeStep.vue`: the app's tile, then what Parchment stands for. */
@Composable
fun WelcomeStep() = OnboardingPage {
    OnboardingHeader(t("onboarding.welcome.title"), t("onboarding.welcome.description"), art = { ParchmentTile(88.dp) })
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        HIGHLIGHTS.forEach { (key, icon) ->
            val title = t("onboarding.welcome.$key")
            val detail = t("onboarding.welcome.${key}Detail")
            Row(
                Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "$title. $detail" },
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** `ParchmentTile.vue`: the logo on a sheet of parchment. */
@Composable
fun ParchmentTile(size: Dp) {
    val shape = RoundedCornerShape(size * 0.225f)
    Box(
        Modifier
            .size(size)
            .shadow(6.dp, shape)
            .background(Brush.linearGradient(listOf(Color(0xFFF7EFE0), Color(0xFFEAD9B9))), shape)
            .border(1.dp, INK.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.parchment_logo), contentDescription = null, tint = INK, modifier = Modifier.fillMaxSize().padding(size * 0.27f))
    }
}

private val INK = Color(0xFF6B4F2A)
