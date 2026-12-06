package app.parchment.lib.mapstyle

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PoiBadgeTest {
    private val colors = """
        {"light":{"food_and_drink":{"plate":"#f6e0cb","ink":"#954d04","ring":"#954d04","lift":"rgba(0,0,0,0.34)"},
                  "default":{"plate":"#eee","ink":"#333","ring":"#333","lift":"rgba(0,0,0,0.3)"}},
         "dark":{"default":{"plate":"#222","ink":"#ccc","ring":"#ccc","lift":"rgba(0,0,0,0.5)"}}}
    """.trimIndent()

    @Test fun `badge colours fall back to the default category`() {
        val palette = PoiBadgePalette.parse(colors)!!
        assertEquals("#954d04", palette.colors("food_and_drink", "light")?.ink)
        assertEquals("#333", palette.colors("medical", "light")?.ink)
        assertEquals("#222", palette.colors("food_and_drink", "dark")?.plate)
        assertNull(PoiBadgePalette.parse("<html>"))
    }

    @Test fun `metrics read the export's numbers`() {
        val metrics = PoiBadgePalette.parseMetrics("""{"plateSize":19,"glyphRatio":0.57,"ringWidth":1.9,"liftBlur":2.2,"liftDrop":0.7}""")!!
        assertEquals(PoiBadgeMetrics(19.0, 0.57, 1.9, 2.2, 0.7), metrics)
    }

    @Test fun `the label borrows the first labelled POI badge layer, without the overlay's own keys`() {
        val style = """
            {"layers":[
              {"id":"POI dots","type":"symbol","source":"x","source-layer":"poi","layout":{"text-field":"a"}},
              {"id":"Building labels","type":"symbol","source":"x","source-layer":"poi","layout":{"text-field":"b"}},
              {"id":"POI badges","type":"symbol","source":"x","source-layer":"poi",
               "layout":{"text-field":["get","name"],"icon-image":"x","text-size":13,"text-anchor":"top"},
               "paint":{"text-color":"#000","text-halo-width":1.5}}
            ]}
        """.trimIndent()
        val look = basemapPoiLook(style)!!
        assertEquals(setOf("text-size", "text-anchor"), look.layout.keys)
        assertEquals(mapOf("text-halo-width" to JsonPrimitive(1.5)), look.paint)
        assertNull(basemapPoiLook("""{"layers":[{"id":"roads","type":"line"}]}"""))
    }
}
