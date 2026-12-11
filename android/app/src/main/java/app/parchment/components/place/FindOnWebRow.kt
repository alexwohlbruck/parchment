package app.parchment.components.place

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.lib.ask.FIND_ON_WEB_SKILL
import app.parchment.lib.i18n.t
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route

/** `FindOnWebRow.vue`: asks Ask to look a business up on the web, for places the map doesn't have yet. */
@Composable
fun FindOnWebRow(query: String, modifier: Modifier = Modifier) {
    val navigator = LocalAppNavigator.current
    CompactListRow(
        headline = { Text(t("place.unmapped.findOnWeb", mapOf("query" to query)), fontWeight = FontWeight.Medium) },
        supporting = { Text(t("place.unmapped.findOnWebHint")) },
        leading = { Icon(painterResource(R.drawable.ic_public), contentDescription = null, modifier = Modifier.size(24.dp)) },
        onClick = { navigator.navigate(Route.Ask(question = query, skill = FIND_ON_WEB_SKILL)) },
        modifier = modifier,
    )
}
