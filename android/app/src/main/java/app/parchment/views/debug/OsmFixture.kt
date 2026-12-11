package app.parchment.views.debug

import app.parchment.services.osm.OsmWriteFixture
import app.parchment.types.DuplicateCandidate
import app.parchment.types.OsmNote
import app.parchment.types.OsmNoteComment
import app.parchment.types.SubmitEditInput
import app.parchment.types.SubmitEditResult

/** Notes in central Charlotte and canned write answers, for the 26 screenshots. Nothing here reaches OpenStreetMap. */
object OsmFixture : OsmWriteFixture {
    private const val NOW = "2026-12-10 15:04:00 UTC"

    override val displayName = "parchment-tester"

    override val notes = listOf(
        OsmNote(
            4_924_649, 35.23914, -80.84607, "open",
            listOf(
                OsmNoteComment("2025-08-23 02:58:42 UTC", action = "opened", text = "Small bar, no name on the door"),
                OsmNoteComment("2026-11-11 11:49:32 UTC", 24_421_803, "RLiner", "commented", "More info such as name would be helpful"),
            ),
            "2025-08-23 02:58:42 UTC",
        ),
        OsmNote(
            5_669_342, 35.21626, -80.82356, "closed",
            listOf(
                OsmNoteComment("2026-12-08 16:30:18 UTC", action = "opened", text = "Independence Park. Gazebo or nearby"),
                OsmNoteComment("2026-12-08 17:28:52 UTC", 83_188, "dannmer", "closed"),
            ),
            "2026-12-08 16:30:18 UTC", "2026-12-08 17:28:52 UTC",
        ),
        OsmNote(
            5_251_881, 35.225111, -80.8424255, "open",
            listOf(OsmNoteComment("2026-04-16 00:56:36 UTC", 12_370_548, "mapper_clt", "opened", "The coffee shop here moved across the street")),
            "2026-04-16 00:56:36 UTC",
        ),
    )

    override val duplicates = listOf(
        DuplicateCandidate("node/11050048012", "Dyad Coffee", "Coffeehouse", 35.2347412, -80.8215861, 4.0),
        DuplicateCandidate("node/13735258392", null, "Cafe", 35.2349, -80.8219, 38.0),
    )

    override fun created(lat: Double, lng: Double, text: String) =
        OsmNote(9_000_001, lat, lng, "open", listOf(OsmNoteComment(NOW, 1, displayName, "opened", text)), NOW)

    override fun applying(action: String, text: String?, status: String?, note: OsmNote) =
        note.copy(comments = note.comments + OsmNoteComment(NOW, 1, displayName, action, text), status = status ?: note.status)

    override fun submitted(input: SubmitEditInput) =
        SubmitEditResult(1, input.element.type, input.element.id ?: -1, (input.element.version ?: 0) + 1)
}
