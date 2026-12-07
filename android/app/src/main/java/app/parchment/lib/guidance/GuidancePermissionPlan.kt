package app.parchment.lib.guidance

// The one permission flow a Start tap runs (14e "Asking for permission"): only the steps still undecided. It never asks for
// background location; that is 18d's flow.

enum class LocationGrant { Undecided, Denied, Approximate, Precise }

enum class GuidancePermissionStep { Explainer, Location, Precise, Notifications }

enum class GuidancePermissionOutcome { Start, Denied, Approximate }

/** [canAsk] is false once the system won't show the location prompt again; [notifications] is null where none is needed. */
fun guidancePermissionSteps(grant: LocationGrant, canAsk: Boolean, notifications: Boolean?, explainerSeen: Boolean): List<GuidancePermissionStep> {
    val steps = buildList {
        when (grant) {
            LocationGrant.Undecided -> add(GuidancePermissionStep.Location)
            LocationGrant.Denied -> if (canAsk) add(GuidancePermissionStep.Location)
            LocationGrant.Approximate -> if (canAsk) add(GuidancePermissionStep.Precise)
            LocationGrant.Precise -> Unit
        }
        if (notifications == false) add(GuidancePermissionStep.Notifications)
    }
    val prompts = steps.any { it == GuidancePermissionStep.Location || it == GuidancePermissionStep.Precise }
    return if (prompts && !explainerSeen) listOf(GuidancePermissionStep.Explainer) + steps else steps
}

fun guidancePermissionOutcome(grant: LocationGrant): GuidancePermissionOutcome = when (grant) {
    LocationGrant.Undecided, LocationGrant.Denied -> GuidancePermissionOutcome.Denied
    LocationGrant.Approximate -> GuidancePermissionOutcome.Approximate
    LocationGrant.Precise -> GuidancePermissionOutcome.Start
}
