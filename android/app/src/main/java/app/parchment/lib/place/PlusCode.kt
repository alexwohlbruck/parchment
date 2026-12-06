package app.parchment.lib.place

import com.google.openlocationcode.OpenLocationCode

/** The Open Location Code for a point, at the web's length of 10. */
fun plusCode(lat: Double, lng: Double): String = OpenLocationCode.encode(lat, lng, 10)
