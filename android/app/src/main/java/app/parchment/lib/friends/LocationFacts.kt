package app.parchment.lib.friends

import app.parchment.lib.i18n.Translate
import java.text.NumberFormat
import kotlin.math.roundToInt

// The friend page's location block (20d).

/** One label and value; [charging] is set on the battery fact only. */
data class LocationFact(val label: String, val value: String, val charging: Boolean? = null)

object LocationFacts {
    private const val MOVING_MPS = 0.5
    private const val FEET_PER_METER = 3.28084
    private const val MPH_PER_MPS = 2.23694
    private const val KMH_PER_MPS = 3.6

    /** Accuracy, altitude (when not zero), speed or stationary, heading and battery, each only when known. */
    fun rows(data: LocationData, imperial: Boolean, t: Translate): List<LocationFact> = buildList {
        data.accuracy?.let { add(LocationFact(t("friends.detail.accuracy"), t("friends.map.accuracy", mapOf("meters" to it.roundToInt().toString())))) }
        data.altitude?.takeIf { it != 0.0 }?.let {
            add(LocationFact(t("friends.detail.altitude"), if (imperial) "${(it * FEET_PER_METER).roundToInt()} ft" else "${it.roundToInt()} m"))
        }
        data.speed?.let {
            val value = when {
                it <= MOVING_MPS -> t("friends.detail.stationary")
                imperial -> "${(it * MPH_PER_MPS).roundToInt()} mph"
                else -> "${(it * KMH_PER_MPS).roundToInt()} km/h"
            }
            add(LocationFact(t("friends.detail.speed"), value))
        }
        data.heading?.let { add(LocationFact(t("friends.detail.heading"), "${it.roundToInt()}°")) }
        data.battery?.let { add(LocationFact(t("friends.detail.battery"), NumberFormat.getPercentInstance().format(it), data.batteryCharging == true)) }
    }
}
