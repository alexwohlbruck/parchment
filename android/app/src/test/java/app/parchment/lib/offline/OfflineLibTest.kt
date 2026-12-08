package app.parchment.lib.offline

import app.parchment.types.OfflineBounds
import app.parchment.types.OfflineLayerOption
import app.parchment.types.OfflinePackageKind
import app.parchment.types.OfflinePart
import app.parchment.types.OfflineRegionStatus
import app.parchment.types.OfflineSource
import app.parchment.types.OfflineSourceKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val midtown = OfflineBounds(-74.0, 40.74, -73.96, 40.77)

private fun vector(id: String, maxzoom: Int = 2, bounds: OfflineBounds? = null) =
    OfflineSource(OfflineSourceKind.Vector, listOf("https://t/$id/{z}/{x}/{y}"), 0, maxzoom, bounds, files = listOf("https://t/$id/style.json"))

class TileMathTest {
    @Test fun `finds the tile under a point`() {
        assertEquals(4824, TileMath.lngToTileX(-73.9855, 14))
        assertEquals(6157, TileMath.latToTileY(40.758, 14))
    }

    @Test fun `counts every tile of every zoom`() {
        assertEquals(listOf(0 to 1, 1 to 1, 2 to 1), TileMath.countTilesByZoom(vector("a"), midtown))
    }

    @Test fun `skips sources whose bounds miss the area`() {
        assertTrue(TileMath.countTilesByZoom(vector("a", 14, OfflineBounds(2.0, 48.0, 3.0, 49.0)), midtown).isEmpty())
    }

    @Test fun `fills templates the way MapLibre picks`() {
        assertEquals("https://b/3/1/2", TileMath.tileUrl(listOf("https://a/{z}/{x}/{y}", "https://b/{z}/{x}/{y}"), 3, 1, 2))
        assertEquals("https://t/2/1/3.png", TileMath.tileUrl(listOf("https://t/{z}/{x}/{-y}.png"), 2, 1, 0))
    }

    @Test fun `only enumerates z x y templates`() {
        assertTrue(TileMath.isEnumerableTemplate("https://t/{z}/{x}/{y}?v=1"))
        assertFalse(TileMath.isEnumerableTemplate("https://t/{quadkey}.png"))
        assertFalse(TileMath.isEnumerableTemplate("https://t/{bbox-epsg-3857}"))
    }

    @Test fun `measures the width across the middle`() {
        assertEquals(85.0, TileMath.boundsWidthKm(OfflineBounds(-74.0, 40.0, -73.0, 41.0)), 0.5)
    }
}

class RegionPlanTest {
    @Test fun `keeps only sources that reach the area, once each`() {
        val plan = RegionPlan.plan(
            midtown,
            listOf(
                OfflineLayerOption("a", "A", null, listOf(vector("nyc"), vector("paris", bounds = OfflineBounds(2.0, 48.0, 3.0, 49.0))), listOf("https://t/index.json")),
                OfflineLayerOption("b", "B", null, listOf(vector("nyc")), listOf("https://t/index.json")),
            ),
        )
        assertEquals(listOf("https://t/nyc/{z}/{x}/{y}"), plan.sources.map { it.tiles[0] })
        assertEquals(listOf("https://t/index.json", "https://t/nyc/style.json"), plan.files)
        assertEquals(5, plan.total)
        assertEquals(0.0, plan.optionBytes["b"]!!, 0.0)
        assertEquals(plan.estimatedBytes, plan.optionBytes["a"]!!, 0.0)
    }

    @Test fun `grows a deep sample toward lower zooms`() {
        assertEquals(20_000.0, RegionPlan.scaledTileBytes(40_000.0, 16, 16), 0.0)
        assertEquals(80_000.0, RegionPlan.scaledTileBytes(40_000.0, 16, 14), 0.0)
        assertEquals(500_000.0, RegionPlan.scaledTileBytes(40_000.0, 16, 9), 0.0)
        assertEquals(2_000.0, RegionPlan.scaledTileBytes(0.0, 16, 16), 0.0)
    }

    @Test fun `is too large past thirty thousand`() {
        val source = OfflineSource(OfflineSourceKind.Vector, listOf("https://t/{z}/{x}/{y}"), 0, 16)
        val option = listOf(OfflineLayerOption("a", "A", null, listOf(source), emptyList()))
        assertTrue(RegionPlan.plan(OfflineBounds(-81.5, 35.0, -80.5, 36.0), option).isTooLarge)
        assertFalse(RegionPlan.plan(OfflineBounds(-80.845, 35.225, -80.84, 35.23), option).isTooLarge)
    }
}

class LayerOptionsTest {
    private val base = LayerOptions.Inputs(
        styleSources = mapOf(
            "basemap" to LayerOptions.StyleSource("vector", listOf("https://api/proxy/barrelman/basemap/{z}/{x}/{y}")),
            "dem" to LayerOptions.StyleSource("raster-dem", listOf("https://dem/{z}/{x}/{y}.webp")),
            "portolan-nyc" to LayerOptions.StyleSource("vector", listOf("https://api/proxy/portolan/nyc/{z}/{x}/{y}.mvt")),
        ),
        glyphs = "https://app/fonts/{fontstack}/{range}.pbf",
        sprite = "https://app/sprites/parchment",
        fontstacks = listOf("Geist Regular"),
        layers = emptyList(),
        groups = emptyList(),
    )

    @Test fun `caps zooms by kind`() {
        assertEquals(14, LayerOptions.offlineSource(LayerOptions.StyleSource("vector", listOf("https://t/{z}/{x}/{y}")))?.maxzoom)
        assertEquals(12, LayerOptions.offlineSource(LayerOptions.StyleSource("raster-dem", listOf("https://t/{z}/{x}/{y}"), maxzoom = 15.0))?.maxzoom)
    }

    @Test fun `refuses hosts that forbid bulk saving, and untiled sources`() {
        assertNull(LayerOptions.offlineSource(LayerOptions.StyleSource("raster", listOf("https://tile.openstreetmap.org/{z}/{x}/{y}.png"))))
        assertNull(LayerOptions.offlineSource(LayerOptions.StyleSource("raster", listOf("https://api.test/proxy/esri/world-imagery/{z}/{y}/{x}"))))
        assertNull(LayerOptions.offlineSource(LayerOptions.StyleSource("geojson")))
        assertNull(LayerOptions.offlineSource(LayerOptions.StyleSource("vector")))
    }

    @Test fun `always offers the basemap with its files, and terrain separately`() {
        val options = LayerOptions.build(base)
        val basemap = options.first { it.id == LayerOptions.BASEMAP_ID }
        assertTrue(basemap.required)
        assertEquals(listOf("https://api/proxy/barrelman/basemap/{z}/{x}/{y}"), basemap.sources.map { it.tiles[0] })
        assertTrue("https://app/sprites/parchment@2x.png" in basemap.files)
        assertTrue("https://app/fonts/Geist Regular/0-255.pbf" in basemap.files)
        assertEquals(4 + LayerOptions.GLYPH_RANGES.size, basemap.files.size)
        assertEquals(OfflineSourceKind.RasterDem, options.first { it.id == LayerOptions.TERRAIN_ID }.sources.first().kind)
    }

    @Test fun `groups layers under their top-level group and leaves their sources to them`() {
        val input = base.copy(
            styleSources = base.styleSources + ("cycle" to LayerOptions.StyleSource("vector", listOf("https://api/proxy/barrelman/cycle/{z}/{x}/{y}"))),
            groups = listOf(LayerOptions.Group("g", "Cycling", "Bike", null), LayerOptions.Group("g2", "Sub", null, "g")),
            layers = listOf(
                LayerOptions.MapLayer("l1", "Lanes", null, "g2", true, JsonPrimitive("cycle")),
                LayerOptions.MapLayer("l2", "Empty", null, null, true, JsonPrimitive("missing")),
            ),
        )
        val options = LayerOptions.build(input)
        assertEquals(listOf(LayerOptions.BASEMAP_ID, LayerOptions.TERRAIN_ID, "g"), options.map { it.id })
        assertEquals(listOf("https://api/proxy/barrelman/cycle/{z}/{x}/{y}"), options.last().sources.map { it.tiles[0] })
        assertEquals(1, options.first().sources.size)
    }

    @Test fun `saves the decks and tunnels with terrain`() {
        val extra = vector("tunnels", 14)
        val terrain = LayerOptions.build(base.copy(terrainExtras = listOf(extra))).first { it.id == LayerOptions.TERRAIN_ID }
        assertEquals(listOf("https://dem/{z}/{x}/{y}.webp", "https://t/tunnels/{z}/{x}/{y}"), terrain.sources.map { it.tiles[0] })
    }

    @Test fun `reads font stacks the way the engine asks for them`() {
        val layers = Json.parseToJsonElement(
            """[{"layout":{"text-font":["Geist Regular","Noto Sans Regular"]}},{"layout":{"text-font":["literal",["Geist Bold"]]}}]""",
        ).jsonArray
        assertEquals(listOf("Geist Regular,Noto Sans Regular", "Geist Bold"), LayerOptions.fontstacks(layers))
    }
}

class OfflineSmallLibTest {
    @Test fun `keeps an area through its last day`() {
        val today = LocalDate.of(2026, 11, 22)
        assertFalse(KeepUntil.isExpired("2026-11-22", today))
        assertTrue(KeepUntil.isExpired("2026-11-21", today))
        assertFalse(KeepUntil.isExpired(null, today))
        assertEquals("2026-12-02", KeepUntil.Preset.Week.day(LocalDate.of(2026, 11, 25)))
    }

    @Test fun `builds package urls to five decimals`() {
        assertEquals(
            "https://api.test/offline/places?bbox=-80.85700,35.21500,-80.83000,35.23700",
            OfflinePackages.url("https://api.test/", OfflinePackageKind.Places, OfflineBounds(-80.857, 35.215, -80.83, 35.237)),
        )
    }

    @Test fun `saves timetable dates through the thirteenth day on`() {
        val (savedAt, until) = OfflinePackages.timetableDates(Instant.parse("2026-12-08T09:00:00Z"), ZoneId.of("UTC"))
        assertEquals("2026-12-08T09:00:00Z", savedAt)
        assertEquals("2026-12-21", until)
    }

    @Test fun `asks for packages in download order`() {
        assertEquals(OfflinePackageKind.entries, OfflinePackages.kinds(OfflinePackages.Feature.entries.toSet()))
        assertEquals(listOf(OfflinePackageKind.Timetable, OfflinePackageKind.Streets), OfflinePackages.kinds(setOf(OfflinePackages.Feature.Directions)))
    }
}

class RegionStyleTest {
    private val origins = listOf("https://map.parchment.app")

    @Test fun `splits sources into packs by their zooms`() {
        val raster = OfflineSource(OfflineSourceKind.Raster, listOf("https://r/{z}/{x}/{y}.png"), 0, 16, tileSize = 256)
        val dem = OfflineSource(OfflineSourceKind.RasterDem, listOf("https://dem/{z}/{x}/{y}.webp"), 0, 12)
        val relief = OfflineSource(OfflineSourceKind.Raster, listOf("https://map.parchment.app/globe/v2/relief/{z}/{x}/{y}.webp"), 0, 4)
        val split = RegionStyle.split(listOf(vector("a"), raster, dem, relief), origins)
        assertEquals(listOf("https://t/a/{z}/{x}/{y}"), split[OfflinePart.Tiles]?.map { it.tiles[0] })
        assertEquals(listOf(raster), split[OfflinePart.Raster])
        assertEquals(listOf(dem), split[OfflinePart.Terrain])
        assertEquals(16.0, OfflinePart.Tiles.maxZoom, 0.0)
        assertEquals(12.0, OfflinePart.Terrain.maxZoom, 0.0)
        assertEquals(15.0, OfflinePart.Raster.maxZoom, 0.0)
    }

    @Test fun `writes only its sources with their zooms`() {
        val style = RegionStyle.json("a1", OfflinePart.Tiles, listOf(vector("detail", 16).copy(styleMaxzoom = 17)))
        assertNull(style["sprite"])
        assertNull(style["glyphs"])
        val sources = style["sources"]!!.jsonObject
        assertEquals(1, sources.size)
        val source = sources["s0"]!!.jsonObject
        assertEquals(listOf("https://t/detail/{z}/{x}/{y}"), source["tiles"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(17, source["maxzoom"]!!.jsonPrimitive.int)
        assertEquals(JsonArray(emptyList()), style["layers"])
    }

    @Test fun `parses its own urls`() {
        assertEquals("https://offline.parchment.invalid/abc/terrain.json", RegionStyle.url("abc", OfflinePart.Terrain))
        assertEquals("abc" to OfflinePart.Terrain, RegionStyle.parse("offline.parchment.invalid", listOf("abc", "terrain.json")))
        assertNull(RegionStyle.parse("example.com", listOf("abc", "terrain.json")))
        assertNull(RegionStyle.parse("offline.parchment.invalid", listOf("abc", "maps.json")))
    }
}

class OfflineProgressTest {
    private fun pack(part: OfflinePart, completed: Long, expected: Long, precise: Boolean = true, complete: Boolean = false, failed: Boolean = false) =
        OfflineProgress.Pack(part, completed, expected, precise, completed * 10, complete, failed)

    @Test fun `uses the plan until the engine knows its count`() {
        val summary = OfflineProgress.summarize(listOf(pack(OfflinePart.Tiles, 10, 20, precise = false)), mapOf(OfflinePart.Tiles to 100), listOf(OfflineProgress.Package.Saved(5)))
        assertEquals(11, summary.saved)
        assertEquals(105L, summary.bytes)
        assertEquals(10, summary.percent)
        assertEquals(50, OfflineProgress.summarize(listOf(pack(OfflinePart.Tiles, 10, 20)), mapOf(OfflinePart.Tiles to 100), emptyList()).percent)
    }

    @Test fun `holds at ninety-nine until every part is complete`() {
        val tilesDone = OfflineProgress.summarize(
            listOf(pack(OfflinePart.Tiles, 20, 20, complete = true)), emptyMap(), listOf(OfflineProgress.Package.Pending, OfflineProgress.Package.Saved(1)),
        )
        assertTrue(tilesDone.percent <= 99)
        assertFalse(tilesDone.complete)
        val all = OfflineProgress.summarize(listOf(pack(OfflinePart.Tiles, 20, 20, complete = true)), emptyMap(), listOf(OfflineProgress.Package.Saved(1)))
        assertTrue(all.complete)
        assertEquals(100, all.percent)
        assertEquals(OfflineRegionStatus.Ready, OfflineProgress.status(all, paused = false))
    }

    @Test fun `fails only once every part has stopped`() {
        val running = OfflineProgress.summarize(listOf(pack(OfflinePart.Tiles, 5, 20)), emptyMap(), listOf(OfflineProgress.Package.Failed))
        assertFalse(running.hasFailed)
        assertEquals(OfflineRegionStatus.Downloading, OfflineProgress.status(running, paused = false))
        val stopped = OfflineProgress.summarize(
            listOf(pack(OfflinePart.Tiles, 20, 20, complete = true), pack(OfflinePart.Terrain, 1, 9, failed = true)),
            emptyMap(),
            listOf(OfflineProgress.Package.Failed, OfflineProgress.Package.Saved(1)),
        )
        assertTrue(stopped.hasFailed)
        assertEquals(2, stopped.failed)
        assertEquals(OfflineRegionStatus.Failed, OfflineProgress.status(stopped, paused = false))
        assertEquals(OfflineRegionStatus.Paused, OfflineProgress.status(stopped, paused = true))
    }

    @Test fun `counts a pack failed after two minutes without progress while online`() {
        val start = 1_000_000L
        val error = start + 10_000
        assertFalse(OfflineProgress.isFailed(error, start, start + 100_000, online = true))
        assertTrue(OfflineProgress.isFailed(error, start, start + 121_000, online = true))
        assertFalse(OfflineProgress.isFailed(error, start, start + 500_000, online = false))
        assertFalse(OfflineProgress.isFailed(start, error, start + 500_000, online = true))
        assertFalse(OfflineProgress.isFailed(null, start, start + 500_000, online = true))
    }
}

