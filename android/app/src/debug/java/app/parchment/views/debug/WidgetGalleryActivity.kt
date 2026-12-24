package app.parchment.views.debug

import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.graphics.createBitmap
import app.parchment.ParchmentApp
import app.parchment.lib.api.ServerPreset
import app.parchment.components.widgets.AroundYouWidget
import app.parchment.components.widgets.NearbyDeparturesWidget
import app.parchment.services.widgets.AroundYouRefresh
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch

/**
 * The real widgets hosted on the wallpaper at launcher sizes, for the design pass (debug builds only). Needs
 * `adb shell appwidget grantbind --package app.parchment.debug` once.
 *
 *     adb shell am start -n app.parchment.debug/app.parchment.views.debug.WidgetGalleryActivity \
 *       --es widgets LeaveByWidgetReceiver:2x2,LeaveByWidgetReceiver:4x2 --ei wallpaper 1 [--ez calm true]
 *
 * `calm` drops the fixture's line problems, for Line status's quiet state.
 */
class WidgetGalleryActivity : Activity() {
    private lateinit var host: AppWidgetHost
    private val ids = mutableListOf<Int>()

    @SuppressLint("ThreadConstraint") // The debug widget fixture only sets sample data in memory.
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as ParchmentApp).container
        WidgetFixture.install(container)
        if (intent.getBooleanExtra("calm", false)) container.widgetStore.update { it.copy(problems = emptyList()) }
        container.scope.launch {
            AroundYouRefresh.refresh(applicationContext, container, System.currentTimeMillis(), WidgetFixture.HERE, ServerPreset.Production.url)
            AroundYouWidget().updateAll(applicationContext)
            NearbyDeparturesWidget().updateAll(applicationContext)
        }
        intent.getIntExtra("wallpaper", 0).takeIf { it > 0 }?.let(::setWallpaper)
        host = AppWidgetHost(this, HOST_ID).also {
            it.deleteHost()
            it.startListening()
        }
        val manager = AppWidgetManager.getInstance(this)
        val density = resources.displayMetrics.density
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, (64 * density).toInt(), 0, 0)
        }
        val row = { LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also(column::addView) }
        var current = row()
        var width = 0
        intent.getStringExtra("widgets").orEmpty().split(',').filter { it.isNotBlank() }.forEach { spec ->
            val (receiver, cells) = spec.split(':')
            val (columns, rows) = cells.split('x').map(String::toInt)
            val size = SizeF(CELL_W * columns - GAP, CELL_H * rows - GAP)
            val provider = ComponentName(packageName, "app.parchment.components.widgets.$receiver")
            val id = host.allocateAppWidgetId().also(ids::add)
            if (!manager.bindAppWidgetIdIfAllowed(id, provider)) return@forEach
            val view = host.createView(this, id, manager.getAppWidgetInfo(id))
            view.updateAppWidgetSize(Bundle(), listOf(size))
            if (width + columns > 4) {
                current = row()
                width = 0
            }
            width += columns
            current.addView(view, LinearLayout.LayoutParams((size.width * density).toInt(), (size.height * density).toInt()).apply {
                val margin = (GAP / 2 * density).toInt()
                setMargins(margin, margin, margin, margin)
            })
        }
        setContentView(FrameLayout(this).apply { addView(column) })
    }

    override fun onDestroy() {
        ids.forEach(host::deleteAppWidgetId)
        host.stopListening()
        super.onDestroy()
    }

    /** Two wallpapers far apart in hue, so Material You tints the widgets two ways. */
    private fun setWallpaper(which: Int) {
        val metrics = resources.displayMetrics
        val bitmap: Bitmap = createBitmap(metrics.widthPixels, metrics.heightPixels)
        val colors = if (which == 1) intArrayOf(0xFF1B4D3E.toInt(), 0xFF7FB77E.toInt()) else intArrayOf(0xFF5B2A86.toInt(), 0xFFE58F65.toInt())
        Canvas(bitmap).drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, metrics.widthPixels.toFloat(), metrics.heightPixels.toFloat(), colors[0], colors[1], Shader.TileMode.CLAMP)
        })
        WallpaperManager.getInstance(this).setBitmap(bitmap)
    }

    private companion object {
        const val HOST_ID = 2323
        /** A Pixel launcher cell, in dp. */
        const val CELL_W = 96f
        const val CELL_H = 104f
        const val GAP = 12f
    }
}
