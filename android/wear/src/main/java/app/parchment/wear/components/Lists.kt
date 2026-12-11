package app.parchment.wear.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

/** The list's stock 4 dp spacing, centred: short screens (a code, a message) sit in the middle of the round face. */
val CenteredItems = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)

/** The list's own default arrangement, for screens that switch between the two. */
val TopItems = Arrangement.spacedBy(4.dp, Alignment.Top)
