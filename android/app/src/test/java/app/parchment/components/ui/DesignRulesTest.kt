package app.parchment.components.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** docs/native/design/android.md: screens take colours and button styles from `components/ui`, never pick their own. */
class DesignRulesTest {
    private val root = File("src/main/java/app/parchment")

    /** Its buttons sit on the transit line's own colour, so they take the line's ink. */
    private val onLineColour = "components/guidance/transit/TransitStageCard.kt"

    /** Screens outside `components/ui`; widgets are Glance and follow the launcher's own styles. */
    private val screens = root.walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .filterNot { it.startsWith(File(root, "components/ui")) || it.startsWith(File(root, "widgets")) }
        .toList()

    private fun violations(pattern: Regex, allowed: Set<String> = emptySet()): List<String> = screens.flatMap { file ->
        val path = file.relativeTo(root).path
        if (path in allowed) return@flatMap emptyList()
        file.readLines().mapIndexedNotNull { index, line -> if (pattern.containsMatchIn(line)) "$path:${index + 1}: ${line.trim()}" else null }
    }

    private fun assertNone(rule: String, found: List<String>) = assertTrue("$rule\n" + found.joinToString("\n"), found.isEmpty())

    @Test
    fun `no white or black backgrounds`() = assertNone(
        "Use a container role from Surfaces.kt; brand logos go in LogoTile.",
        violations(
            Regex("""background\((androidx\.compose\.ui\.graphics\.)?Color\.(White|Black)\b(?!\.copy)|containerColor = Color\.(White|Black)\b|Color\(0x[fF]{2}([fF]{6}|0{6})\)"""),
            allowed = setOf(
                // A QR code needs its quiet zone white to scan.
                "components/identity/TransferIdentityDialog.kt",
                // Drawn on the map or over street imagery, not on a surface.
                "components/map/OffscreenMarkerHint.kt",
                "components/map/RouteBuilderLayer.kt",
                "components/map/streetview/StreetViewScreen.kt",
            ),
        ),
    )

    @Test
    fun `no outlined buttons or cards`() = assertNone(
        "Secondary actions are FilledTonalButton; grouped content is a Card on groupedContainer.",
        violations(Regex("""(?<![\w.])(OutlinedButton|OutlinedCard)\("""), allowed = setOf(onLineColour)),
    )

    @Test
    fun `no hand-picked button colours`() = assertNone(
        "Use the stock button for its role, or DestructiveTextButton.",
        violations(
            Regex("""ButtonDefaults\.(buttonColors|filledTonalButtonColors|outlinedButtonColors|textButtonColors|elevatedButtonColors)\("""),
            allowed = setOf(onLineColour),
        ),
    )
}
