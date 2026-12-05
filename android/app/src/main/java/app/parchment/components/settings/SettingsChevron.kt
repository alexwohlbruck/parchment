package app.parchment.components.settings

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.painterResource
import app.parchment.R

/** The trailing chevron of a row that opens a page. */
@Composable
fun SettingsChevron() {
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
}
