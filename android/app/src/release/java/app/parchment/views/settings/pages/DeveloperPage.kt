package app.parchment.views.settings.pages

import androidx.compose.runtime.Composable

/** Release and profile builds have no Developer page; `/settings/developer` never parses to it there. */
@Composable
@Suppress("UNUSED_PARAMETER")
fun DeveloperPage(onBack: () -> Unit) = Unit
