package app.parchment.components.map

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import org.maplibre.android.maps.MapView
import kotlin.math.hypot

/**
 * The map view, noting the input that started each gesture (spec 10e's rule: a mouse acts as a pointer, a finger or
 * stylus as touch) and whether it's the second press of a double tap, whose hold is a quick zoom. A mouse's secondary
 * click goes to [onSecondaryClick] and never reaches the map's gestures.
 */
@SuppressLint("ViewConstructor")
internal class MapInputView(context: Context) : MapView(context) {
    var startedByMouse = false
        private set
    var inDoubleTap = false
        private set
    var onSecondaryClick: ((x: Float, y: Float) -> Unit)? = null
    var onGestureStart: ((byMouse: Boolean) -> Unit)? = null

    /** Sees every touch before the map's gestures, without taking it: the canvas editor's Doodle. */
    var touchObserver: ((MotionEvent) -> Unit)? = null

    private val doubleTapSlop = ViewConfiguration.get(context).scaledDoubleTapSlop.toFloat()
    private var secondaryClick = false
    private var lastUpAt = Long.MIN_VALUE / 2
    private var lastUpX = 0f
    private var lastUpY = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchObserver?.invoke(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startedByMouse = event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
                inDoubleTap = event.eventTime - lastUpAt <= ViewConfiguration.getDoubleTapTimeout() &&
                    hypot(event.x - lastUpX, event.y - lastUpY) <= doubleTapSlop
                secondaryClick = startedByMouse && event.isButtonPressed(MotionEvent.BUTTON_SECONDARY)
                onGestureStart?.invoke(startedByMouse)
                if (secondaryClick) onSecondaryClick?.invoke(event.x, event.y)
            }
            MotionEvent.ACTION_UP -> {
                lastUpAt = event.eventTime
                lastUpX = event.x
                lastUpY = event.y
            }
        }
        if (!secondaryClick) return super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) secondaryClick = false
        return true
    }
}
