package app.parchment.lib.links

import app.parchment.lib.router.RoutePath
import app.parchment.router.Route
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkFormatTest {
    private val table = Json.parseToJsonElement(File("../../web/src/test/fixtures/links/links.json").readText())
        .jsonObject["links"]!!.jsonArray.map { it.jsonObject }

    @Test
    fun opensEveryLinkInTheSharedTable() {
        for (row in table) {
            val name = row["name"]!!.jsonPrimitive.content
            val path = LinkFormat.path(row["input"]!!.jsonPrimitive.content)
            assertEquals(name, row["path"]!!.jsonPrimitive.content, path)
            assertNotEquals(name, Route.NotFound::class, RoutePath.parse(path)::class)
        }
    }

    @Test
    fun leavesTheAppsOwnPathsToTheRouter() {
        assertNull(LinkFormat.formatPath("/search?q=tacos"))
        assertNull(LinkFormat.formatPath("/place?query=Park"))
    }
}
