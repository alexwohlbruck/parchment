package app.parchment.lib.map

import app.parchment.lib.map.lighting.CastShadow
import app.parchment.lib.mapstyle.MapControls
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The exported `controls.json` shading, resolved as `applyBuildingShade` and `setShadowMode` do. */
class BuildingShadingTest {
    private val controls by lazy {
        val dir = File("../../web/public/styles/v1")
        MapControls.parse(dir.listFiles { f -> f.name.matches(Regex("controls\\.[0-9a-f]+\\.json")) }!!.single().readText())
    }
    private val noon = CastShadow(0.6 to 0.7, 1.2, 0.4, 1.0, 1.0)
    private fun resolve(flavor: String = "light", style: String = "charlotte", mode: ShadowMode = ShadowMode.Always, shadow: CastShadow = noon) =
        buildingShading(controls, flavor, style, mode, shadow, minZoom = 14.0, screenScale = 2.0, opacity = 1.0)!!

    @Test fun `scales the edge and follows the sun`() {
        val shading = resolve(shadow = noon.copy(strength = 0.3))
        assertEquals(3.8, shading.tuning.edgeWidth!!, 1e-9)
        assertEquals(listOf(0.6, 0.7), shading.tuning.shadowOffset)
        assertEquals(0.25 * 0.3, shading.tuning.shadowAlpha!!, 1e-9)
        assertEquals(0.4, shading.heightScale, 0.0)
        assertEquals(0.1, shading.light.intensity, 0.0)
    }

    @Test fun `takes the map style's tints and the flavor's tuning`() {
        assertEquals(listOf(1.05, 1.0, 0.9), resolve(style = "chart").tuning.sunTint)
        assertEquals(listOf(1.04, 1.01, 0.95), resolve().tuning.sunTint)
        val dark = resolve(flavor = "dark")
        assertEquals(0.6, dark.tuning.lightIntensity!!, 0.0)
        assertEquals(1.0, dark.tuning.facades!!.night, 0.0)
        assertEquals(0.19, dark.light.intensity, 0.0)
    }

    @Test fun `maps each shadow mode`() {
        assertEquals(0.0, resolve(mode = ShadowMode.Off).visibility, 0.0)
        assertNull(resolve(mode = ShadowMode.Off).pitchRamp)
        assertEquals(2.0 to 8.0, resolve(mode = ShadowMode.Tilted).pitchRamp)
        assertEquals(1.0, resolve(mode = ShadowMode.Tilted).visibility, 0.0)
        assertEquals(1.0, resolve(mode = ShadowMode.Always).visibility, 0.0)
        assertNull(resolve(mode = ShadowMode.Always).pitchRamp)
        assertEquals(ShadowMode.Always, ShadowMode.from(null))
        assertEquals(ShadowMode.Tilted, ShadowMode.from("tilted"))
    }

    @Test fun `developer levers replace the tuning before scaling`() {
        val tuned = buildingShading(controls, "light", "charlotte", ShadowMode.Always, noon, 14.0, 2.0, 1.0,
            ShadeOverrides(levers = mapOf("edgeWidth" to 1.0, "strength" to 0.6), groundEffects = false, lightIntensity = 0.4))!!
        assertEquals(2.0, tuned.tuning.edgeWidth!!, 1e-9)
        assertEquals(0.6, tuned.tuning.strength!!, 0.0)
        assertEquals(0.4, tuned.light.intensity, 0.0)
        assertEquals(false, tuned.groundEffects)
        assertEquals(1.9, shadingTuning(controls, "light", "charlotte")!!.levers()["edgeWidth"]!!, 1e-9)
    }

    @Test fun `has no shading for an unknown flavor`() {
        assertNull(buildingShading(controls, "sepia", "charlotte", ShadowMode.Always, noon, null, 1.0, 1.0))
    }

    @Test fun `terrain shades its relief`() {
        assertEquals(2.5, controls.terrain3d.terrain.shading, 0.0)
    }
}
