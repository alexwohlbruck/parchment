package app.parchment.services.watch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.text.Html
import androidx.core.graphics.createBitmap
import app.parchment.AppContainer
import app.parchment.lib.watch.WatchSnapshotRequest
import app.parchment.styles.AccentChoice
import app.parchment.styles.AccentColor
import java.io.ByteArrayOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * The watch's maps (*Map rendering*): the user's dark basemap from the engine's snapshotter, with the route in the
 * accent, the ends and a friend's picture drawn by the phone, round-cropped for a round face, as PNG.
 */
class WatchSnapshotRenderer(private val context: Context, private val container: AppContainer) {
    suspend fun render(request: WatchSnapshotRequest, here: LatLng? = null): ByteArray? {
        val settings = container.mapStore.settings.value
        val basemap = runCatching { container.basemapStyleService.load(settings.variant(true), container.serverStore.selected.value, settings.mapProjection) }.getOrNull() ?: return null
        val route = request.route.map { LatLng(it[1], it[0]) }
        val centre = request.centre?.let { LatLng(it[1], it[0]) }
        val snapshot = snapshot(basemap.json, request, route, centre) ?: return null
        val bitmap = snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(bitmap)
        val density = context.resources.displayMetrics.density
        val accent = accentColour()
        if (route.size > 1) {
            val path = Path()
            route.forEachIndexed { i, point -> snapshot.pixelForLatLng(point).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) } }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5 * density; color = accent; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND })
            dot(canvas, snapshot, route.last(), accent, 7 * density)
        }
        here?.let { dot(canvas, snapshot, it, Color.rgb(66, 133, 244), 6 * density) }
        request.friend?.let { handle -> centre?.let { friendPin(canvas, snapshot, it, handle, 18 * density, accent) } }
        val credit = snapshot.attributions.joinToString(" ") { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }.trim()
        val out = if (request.round) roundCrop(bitmap) else bitmap
        drawCredit(Canvas(out), out.width, out.height, credit, density)
        return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private suspend fun snapshot(json: String, request: WatchSnapshotRequest, route: List<LatLng>, centre: LatLng?): MapSnapshot? = withContext(Dispatchers.Main) {
        val options = MapSnapshotter.Options(request.widthPx, request.heightPx)
            .withStyleBuilder(Style.Builder().fromJson(json))
            .withPixelRatio(1f)
            .withLogo(false)
            .apply { showAttribution = false }
        if (route.size > 1) {
            val pad = request.widthPx / (if (request.round) 5 else 10)
            options.withRegion(LatLngBounds.Builder().includes(route).build()).withPadding(pad, pad, pad, pad)
        } else if (centre != null) {
            options.withCameraPosition(CameraPosition.Builder().target(centre).zoom(request.zoom ?: DEFAULT_ZOOM).build())
        }
        val snapshotter = MapSnapshotter(context, options)
        suspendCancellableCoroutine { continuation ->
            snapshotter.start({ continuation.resume(it) }, { continuation.resume(null) })
            continuation.invokeOnCancellation { snapshotter.cancel() }
        }
    }

    private fun accentColour(): Int {
        val accent = (container.themeStore.accent.value as? AccentChoice.Accent)?.color ?: AccentColor.DEFAULT
        return accent.dark.primary.toInt()
    }

    private fun dot(canvas: Canvas, snapshot: MapSnapshot, at: LatLng, colour: Int, radius: Float) {
        val p = snapshot.pixelForLatLng(at)
        canvas.drawCircle(p.x, p.y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawCircle(p.x, p.y, radius * 0.7f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour })
    }

    /** The friend's own picture as their pin, where the widgets saved it; their place's dot otherwise. */
    private fun friendPin(canvas: Canvas, snapshot: MapSnapshot, at: LatLng, handle: String, radius: Float, fallback: Int) {
        val file = container.widgetStore.cache().friends.firstOrNull { it.handle == handle }?.avatar?.let(container.widgetStore::picture)
        val picture = file?.takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } ?: return dot(canvas, snapshot, at, fallback, radius / 2)
        val p = snapshot.pixelForLatLng(at)
        val scaled = Bitmap.createScaledBitmap(picture, (radius * 2).toInt(), (radius * 2).toInt(), true)
        canvas.drawCircle(p.x, p.y, radius + 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        val shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(android.graphics.Matrix().apply { setTranslate(p.x - radius, p.y - radius) }) }
        canvas.drawCircle(p.x, p.y, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
    }

    private fun roundCrop(source: Bitmap): Bitmap {
        val out = createBitmap(source.width, source.height)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawCircle(source.width / 2f, source.height / 2f, minOf(source.width, source.height) / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /** The basemap's credit, small and centred low, inside a round crop's safe area. */
    private fun drawCredit(canvas: Canvas, width: Int, height: Int, credit: String, density: Float) {
        if (credit.isEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(200, 255, 255, 255); textSize = 9 * density; textAlign = Paint.Align.CENTER }
        canvas.drawText(credit, width / 2f, height * CREDIT_Y, paint)
    }

    private companion object {
        const val DEFAULT_ZOOM = 15.0
        const val CREDIT_Y = 0.86f
    }
}
