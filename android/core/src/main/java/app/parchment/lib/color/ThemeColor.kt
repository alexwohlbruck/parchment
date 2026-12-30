package app.parchment.lib.color

/** The web's `ThemeColor` (`lib/color/theme-color.ts`). [Primary] is the app's accent, so it has no ramp. */
enum class ThemeColor(val hue: PaletteHue?) {
    Parchment(PaletteHue.Parchment),
    Ink(PaletteHue.Ink),
    Compass(PaletteHue.Compass),
    Coral(PaletteHue.Coral),
    Amber(PaletteHue.Amber),
    Peach(PaletteHue.Peach),
    Citrine(PaletteHue.Citrine),
    Olive(PaletteHue.Olive),
    Forest(PaletteHue.Forest),
    Moss(PaletteHue.Moss),
    Teal(PaletteHue.Teal),
    Sky(PaletteHue.Sky),
    Cobalt(PaletteHue.Cobalt),
    Periwinkle(PaletteHue.Periwinkle),
    Indigo(PaletteHue.Indigo),
    Violet(PaletteHue.Violet),
    Iris(PaletteHue.Iris),
    Magenta(PaletteHue.Magenta),
    Primary(null),
    ;

    /** The stored string, e.g. `cobalt`. */
    val id = name.lowercase()

    companion object {
        /** Unknown values, such as colours the web has since removed, fall back to [Cobalt]. */
        fun parse(value: String?): ThemeColor = entries.firstOrNull { it.id == value } ?: Cobalt
    }
}

/** One shade of the ramp, 50…950, as ARGB. */
fun PaletteHue.shade(shade: Int): Long = ramp[PaletteHue.SHADES.indexOf(shade)]
