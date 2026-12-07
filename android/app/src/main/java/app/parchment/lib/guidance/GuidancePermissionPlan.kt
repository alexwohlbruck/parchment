package app.parchment.lib.guidance

// The one permission flow a Start tap runs (14e "Asking for permission"): only the steps still undecided. It never asks for
// background location; that is 18d's flow.

enum class LocationGrant { Undecided, Denied, Approximate, Precise }

enum class GuidancePermissionStep { Explainer, Location, Precise, Notifications }

enum class GuidancePermissionOutcome { Start, Denied, Approximate }

/**
 * The explainer leads the first Start of every install, whatever is granted. [canAsk] is false once the system won't
 * show the location prompt again; [notifications] is null where none is needed.
 */
fun guidancePermissionSteps(grant: LocationGrant, canAsk: Boolean, notifications: Boolean?, explainerSeen: Boolean): List<GuidancePermissionStep> = buildList {
    if (!explainerSeen) add(GuidancePermissionStep.Explainer)
    when (grant) {
        LocationGrant.Undecided -> add(GuidancePermissionStep.Location)
        LocationGrant.Denied -> if (canAsk) add(GuidancePermissionStep.Location)
        LocationGrant.Approximate -> if (canAsk) add(GuidancePermissionStep.Precise)
        LocationGrant.Precise -> Unit
    }
    if (notifications == false) add(GuidancePermissionStep.Notifications)
}

fun guidancePermissionOutcome(grant: LocationGrant): GuidancePermissionOutcome = when (grant) {
    LocationGrant.Undecided, LocationGrant.Denied -> GuidancePermissionOutcome.Denied
    LocationGrant.Approximate -> GuidancePermissionOutcome.Approximate
    LocationGrant.Precise -> GuidancePermissionOutcome.Start
}

/** [asked] is whether this flow has shown the location prompt before. */
fun locationGrant(fine: Boolean, coarse: Boolean, asked: Boolean): LocationGrant = when {
    fine -> LocationGrant.Precise
    coarse -> LocationGrant.Approximate
    asked -> LocationGrant.Denied
    else -> LocationGrant.Undecided
}

/** The system stops showing a prompt once it's been refused twice, which leaves no rationale to show. */
fun canAskLocation(asked: Boolean, rationale: Boolean): Boolean = !asked || rationale
