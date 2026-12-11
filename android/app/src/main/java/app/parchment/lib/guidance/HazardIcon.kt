package app.parchment.lib.guidance

// The web's lib/guidance/hazard-icon.ts: hazard glyphs drawn for a 24×24 box, stroked; most are lucide's (ISC).

private const val TRIANGLE = "m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3M12 9v4M12 17h.01"

private const val FOOTPRINTS =
    "M4 16v-2.38C4 11.5 2.97 10.5 3 8c.03-2.72 1.49-6 4.5-6C9.37 2 10 3.8 10 5.5c0 3.11-2 5.66-2 8.68V16a2 2 0 1 1-4 0ZM20 20v-2.38c0-2.12 1.03-3.12 1-5.62-.03-2.72-1.49-6-4.5-6C14.63 6 14 7.8 14 9.5c0 3.11 2 5.66 2 8.68V20a2 2 0 1 0 4 0ZM16 17h4M4 13h4"
private const val WAVES =
    "M2 6c.6.5 1.2 1 2.5 1C7 7 7 5 9.5 5c2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1M2 12c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1M2 18c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 2.6 0 2.4 2 5 2 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1"
private const val BIKE =
    "M2 17.5a3.5 3.5 0 1 0 7 0 3.5 3.5 0 1 0-7 0M15 17.5a3.5 3.5 0 1 0 7 0 3.5 3.5 0 1 0-7 0M14 5a1 1 0 1 0 2 0 1 1 0 1 0-2 0M12 17.5V14l-3-3 4-3 2 3h2"
private const val TRAM =
    "M6 3h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM4 11h16M12 3v8m-4 8-2 3m12 0-2-3M8 15h.01M16 15h.01"
private const val STRUCK = "M2 2l20 20"

private val PATHS = mapOf(
    "crosswalk" to FOOTPRINTS,
    "ford" to WAVES,
    "sharp_curve" to "M7 21v-7c0-5 10-5 10-10M13 3.5 17 4l.5 4",
    "steep_grade" to "m8 3 4 8 5-5 5 15H2L8 3z",
    "steps" to "M3 20h5v-5h5v-5h5V5h3",
    "shared_space" to
        "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M16 3.13a4 4 0 0 1 0 7.74M22 21v-2a4 4 0 0 0-3-3.87M5 7a4 4 0 1 0 8 0 4 4 0 1 0-8 0",
    "stop" to
        "M2.586 16.726A2 2 0 0 1 2 15.312V8.688a2 2 0 0 1 .586-1.414l4.688-4.688A2 2 0 0 1 8.688 2h6.624a2 2 0 0 1 1.414.586l4.688 4.688A2 2 0 0 1 22 8.688v6.624a2 2 0 0 1-.586 1.414l-4.688 4.688a2 2 0 0 1-1.414.586H8.688a2 2 0 0 1-1.414-.586zM8 12h8",
    "give_way" to "M10.27 20a2 2 0 0 0 3.46 0l8-14A2 2 0 0 0 20 3H4a2 2 0 0 0-1.73 3Z",
    "tram_tracks" to TRAM,
    "tram_crossing" to TRAM,
    "unlit" to "M16.8 11.2c.8-.9 1.2-2 1.2-3.2a6 6 0 0 0-9.3-5M2 2l20 20M6.3 6.3a4.67 4.67 0 0 0 1.2 5.2c.7.7 1.3 1.5 1.5 2.5M9 18h6M10 22h4",
    "flood_prone" to WAVES,
    "icy_bridge" to
        "m10 20-1.25-2.5L6 18M10 4 8.75 6.5 6 6m8 14 1.25-2.5L18 18m-4-14 1.25 2.5L18 6m-1 15-3-6h-4m7-12-3 6 1.5 3M2 12h6.5L10 9m10 1-1.5 2 1.5 2m2-2h-6.5L14 15m-10-5 1.5 2L4 14m3 7 3-6-1.5-3M7 3l3 6h4",
    "school_zone" to
        "M14 22v-4a2 2 0 1 0-4 0v4m8-12 3.447 1.724a1 1 0 0 1 .553.894V20a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-7.382a1 1 0 0 1 .553-.894L6 10m12-5v17M4 6l7.106-3.553a2 2 0 0 1 1.788 0L20 6M6 5v17M10 9a2 2 0 1 0 4 0 2 2 0 1 0-4 0",
    "traffic_calming" to "M2 18h20M5 18c0-3.9 3.1-7 7-7s7 3.1 7 7",
    "no_sidewalk" to FOOTPRINTS + STRUCK,
    "low_clearance" to "M12 17V3m-6 8 6 6 6-6m1 10H5",
    "toll" to "M2 8a6 6 0 1 0 12 0 6 6 0 1 0-12 0m16.09 2.37A6 6 0 1 1 10.34 18M7 6h1v4m8.71 3.88.7.71-2.82 2.82",
    "speed_camera" to
        "M16.75 12h3.632a1 1 0 0 1 .894 1.447l-2.034 4.069a1 1 0 0 1-1.708.134l-2.124-2.97M17.106 9.053a1 1 0 0 1 .447 1.341l-3.106 6.211a1 1 0 0 1-1.342.447L3.61 12.3a2.92 2.92 0 0 1-1.3-3.91L3.69 5.6a2.92 2.92 0 0 1 3.92-1.3zM2 19h3.76a2 2 0 0 0 1.8-1.1L9 15M2 21v-4M7 9h.01",
    "dismount" to BIKE,
    "bike_lane_end" to BIKE + STRUCK,
    "bike_lane_start" to BIKE,
    "bike_track_start" to BIKE,
    "movable_bridge" to
        "M12 10.189V14M12 2v3m7 8V7a2 2 0 0 0-2-2H7a2 2 0 0 0-2 2v6m14.38 7A11.6 11.6 0 0 0 21 14l-8.188-3.639a2 2 0 0 0-1.624 0L3 14a11.6 11.6 0 0 0 2.81 7.76M2 21c.6.5 1.2 1 2.5 1 2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1s1.2 1 2.5 1c2.5 0 2.5-2 5-2 1.3 0 1.9.5 2.5 1",
)

const val HAZARD_ICON_STROKE = 2.2

/** The kind's SVG path, a warning triangle for kinds without their own. */
fun hazardIcon(kind: String): String = PATHS[kind] ?: TRIANGLE
