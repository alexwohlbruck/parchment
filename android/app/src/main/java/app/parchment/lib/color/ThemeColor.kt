package app.parchment.lib.color

/** The web palette's named hues (`lib/color/palette.ts`): the 300, 500 and 700 shades of each. */
enum class ThemeColor(val shade300: Long, val shade500: Long, val shade700: Long) {
    Parchment(0xFFDEC8A6, 0xFFA18559, 0xFF654F2C),
    Cobalt(0xFF51C9FF, 0xFF0089E9, 0xFF00519E),
    Forest(0xFFA3C095, 0xFF5A7E47, 0xFF314D21),
    Coral(0xFFFF9C75, 0xFFD84A00, 0xFF8F1900),
    Iris(0xFFE89CF9, 0xFFB24DC8, 0xFF731F85),
    Magenta(0xFFFF90DF, 0xFFCE35A8, 0xFF88006C),
    Amber(0xFFFDA85D, 0xFFCA5D00, 0xFF852E00),
    Teal(0xFF5ED3D3, 0xFF00989A, 0xFF005F61),
    Sky(0xFF52CFF3, 0xFF0093C1, 0xFF005B7F),
    Indigo(0xFFA5B6FF, 0xFF6471E9, 0xFF393E9E),
    Violet(0xFFB4AEFF, 0xFF7965F0, 0xFF4934A3),
}
