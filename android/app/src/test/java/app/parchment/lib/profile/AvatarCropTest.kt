package app.parchment.lib.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class AvatarCropTest {
    private val landscape = ImageSize(800.0, 400.0)
    private val viewport = 200.0

    @Test
    fun `centres the image so its short side fills the viewport`() {
        val crop = initialCrop(landscape, viewport)
        assertEquals(CropState(-100.0, 0.0, 1.0), crop)
        val rect = sourceRect(crop, landscape, viewport)
        assertEquals(200.0, rect.x, 1e-9)
        assertEquals(0.0, rect.y, 1e-9)
        assertEquals(400.0, rect.size, 1e-9)
    }

    @Test
    fun `never lets the image uncover the viewport`() {
        assertEquals(CropState(0.0, 0.0, 1.0), clampCrop(CropState(50.0, 30.0, 1.0), landscape, viewport))
        assertEquals(CropState(-200.0, 0.0, 1.0), clampCrop(CropState(-999.0, -999.0, 1.0), landscape, viewport))
    }

    @Test
    fun `limits zoom`() {
        assertEquals(1.0, clampCrop(CropState(0.0, 0.0, 0.5), landscape, viewport).zoom, 0.0)
        assertEquals(MAX_ZOOM, clampCrop(CropState(0.0, 0.0, 99.0), landscape, viewport).zoom, 0.0)
    }

    @Test
    fun `keeps the point under the focus fixed`() {
        val start = initialCrop(landscape, viewport)
        val before = sourceRect(start, landscape, viewport)
        val after = sourceRect(zoomAround(start, 2.0, 100.0, 100.0, landscape, viewport), landscape, viewport)

        assertEquals(before.size / 2, after.size, 1e-9)
        assertEquals(before.x + before.size / 2, after.x + after.size / 2, 1e-9)
        assertEquals(before.y + before.size / 2, after.y + after.size / 2, 1e-9)
    }

    @Test
    fun `crops to a square of at most 512 px`() {
        assertEquals(512.0, outputSize(3024.0), 0.0)
        assertEquals(300.0, outputSize(300.0), 0.0)
    }
}
