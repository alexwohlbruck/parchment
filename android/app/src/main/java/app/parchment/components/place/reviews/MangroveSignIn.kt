package app.parchment.components.place.reviews

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.services.place.MangroveProvider

private val PROVIDERS = listOf(MangroveProvider.Osm to "OpenStreetMap", MangroveProvider.Bluesky to "Bluesky", MangroveProvider.Google to "Google", MangroveProvider.GitHub to "GitHub")

/** `MangroveSignIn.vue`: the accounts Mangrove's signer can sign in with, shown while a review waits on a session. */
@Composable
fun MangroveSignIn(waiting: Boolean, onSignIn: (MangroveProvider) -> Unit, onCancel: () -> Unit) {
    val t = rememberTranslate()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(t("place.reviews.signIn.title"), style = MaterialTheme.typography.titleSmall)
            Text(t("place.reviews.signIn.description"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (waiting) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(t("place.reviews.signIn.waiting"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PROVIDERS.forEach { (provider, name) ->
                    ProviderButton(name, if (provider == MangroveProvider.Osm) R.drawable.ic_brand_openstreetmap else null, brand = true) { onSignIn(provider) }
                }
                ProviderButton(t("place.reviews.signIn.passkey"), R.drawable.ic_passkey) { onSignIn(MangroveProvider.Passkey) }
            }
        }
        TextButton(onClick = onCancel) { Text(t("general.cancel")) }
    }
}

@Composable
private fun ProviderButton(label: String, icon: Int?, brand: Boolean = false, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth(), contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, tint = if (brand) Color.Unspecified else MaterialTheme.colorScheme.primary, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        }
        Text(label, maxLines = 1)
    }
}
