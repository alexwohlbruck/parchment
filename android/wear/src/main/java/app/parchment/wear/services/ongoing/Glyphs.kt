package app.parchment.wear.services.ongoing

import androidx.annotation.DrawableRes
import app.parchment.lib.directions.ManeuverKind
import app.parchment.wear.R

/**
 * Exception E3 as a vector resource, for the ongoing chip and the notification: the watch face draws only resource
 * icons. Generated from the shared paths; `ManeuverDrawablesTest` keeps them in step.
 */
@DrawableRes
fun maneuverDrawable(kind: ManeuverKind): Int = when (kind) {
    ManeuverKind.Straight -> R.drawable.ic_maneuver_straight
    ManeuverKind.SlightLeft -> R.drawable.ic_maneuver_slight_left
    ManeuverKind.SlightRight -> R.drawable.ic_maneuver_slight_right
    ManeuverKind.Left -> R.drawable.ic_maneuver_left
    ManeuverKind.Right -> R.drawable.ic_maneuver_right
    ManeuverKind.SharpLeft -> R.drawable.ic_maneuver_sharp_left
    ManeuverKind.SharpRight -> R.drawable.ic_maneuver_sharp_right
    ManeuverKind.KeepLeft -> R.drawable.ic_maneuver_keep_left
    ManeuverKind.KeepRight -> R.drawable.ic_maneuver_keep_right
    ManeuverKind.UTurn -> R.drawable.ic_maneuver_uturn
    ManeuverKind.Roundabout -> R.drawable.ic_maneuver_roundabout
    ManeuverKind.Arrive -> R.drawable.ic_maneuver_arrive
    ManeuverKind.Board -> R.drawable.ic_maneuver_board
}
