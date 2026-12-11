package app.parchment.components.directions

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.parchment.components.ui.sharedPageContainer

private data class TripTransitionKey(val tripId: String)

/** A trip's row in Directions, or its page, that grows into the other when the trip opens or closes (00c's container transform). */
@Composable
fun Modifier.tripContainer(tripId: String) = sharedPageContainer(TripTransitionKey(tripId))
