package app.parchment.components.map

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import app.parchment.lib.map.DragMotion
import app.parchment.lib.map.PointerDrag
import app.parchment.lib.map.PointerGestures
import app.parchment.lib.map.ScrollAction
import app.parchment.lib.map.ScrollInput
import app.parchment.lib.map.dragMotion
import app.parchment.lib.map.scrollAction
import app.parchment.lib.map.trackpadZoomLevels
import app.parchment.lib.map.wheelZoomLevels
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import kotlin.math.hypot

/**
 * The map view, noting the input that started each gesture (spec 10e's rule: a mouse acts as a pointer, a finger or
 * stylus as touch) and whether it's the second press of a double tap, whose hold is a quick zoom. A mouse's secondary
 * click goes to [onSecondaryClick] and never reaches the map's gestures; in [PointerGestures.Classic] a secondary drag
 * turns and tilts instead, and the click opens the menu only if the mouse didn't move.
 */
@SuppressLint("ViewConstructor")
internal class MapInputView(context: Context, options: MapLibreMapOptions) : MapView(context, options) {
    var startedByMouse = false
        private set
    var inDoubleTap = false
        private set
    var onSecondaryClick: ((x: Float, y: Float) -> Unit)? = null

    /** A mouse drag that turns or tilts the map ([dragMotion]), by [dx] and [dy] dp since the last move (24c). */
    var onPointerDrag: ((motion: DragMotion, dx: Float, dy: Float) -> Unit)? = null
    var onPointerDragEnd: (() -> Unit)? = null
    var onGestureStart: ((byMouse: Boolean) -> Unit)? = null

    var pointerGestures = PointerGestures.Natural

    /** Zooms by a number of levels about a point in the view: the wheel, and the trackpad when it zooms (24c). */
    var onPointerZoom: ((levels: Double, x: Float, y: Float) -> Unit)? = null

    /** Moves the map's content by pixels: a trackpad that scrolls rather than swipes, set to pan. */
    var onPointerPan: ((dx: Float, dy: Float) -> Unit)? = null

    /** Sees every touch before the map's gestures, without taking it: the canvas editor's Doodle. */
    var touchObserver: ((MotionEvent) -> Unit)? = null

    private val doubleTapSlop = ViewConfiguration.get(context).scaledDoubleTapSlop.toFloat()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var secondaryClick = false
    private var turnDrag: DragMotion? = null
    private var turning = false
    private var downX = 0f
    private var downY = 0f
    private var dragX = 0f
    private var dragY = 0f
    private val density = resources.displayMetrics.density
    private val scrollFactor = ViewConfiguration.get(context).scaledVerticalScrollFactor
    private var swipeZoom = false
    private var swipeX = 0f
    private var swipeY = 0f
    private var lastUpAt = Long.MIN_VALUE / 2
    private var lastUpX = 0f
    private var lastUpY = 0f

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        touchObserver?.invoke(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            swipeZoom = event.isTwoFingerSwipe() && onPointerZoom != null &&
                scrollAction(ScrollInput.Trackpad, pointerGestures) == ScrollAction.Zoom
            swipeX = event.x
            swipeY = event.y
        }
        if (swipeZoom) {
            // The swipe's fake finger moves from where the pointer was, which stays the point to hold.
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                onPointerZoom?.invoke(trackpadZoomLevels((event.y - swipeY) / density), swipeX, swipeY)
                swipeY = event.y
            }
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) swipeZoom = false
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startedByMouse = event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
                inDoubleTap = event.eventTime - lastUpAt <= ViewConfiguration.getDoubleTapTimeout() &&
                    hypot(event.x - lastUpX, event.y - lastUpY) <= doubleTapSlop
                secondaryClick = startedByMouse && event.isButtonPressed(MotionEvent.BUTTON_SECONDARY)
                turnDrag = if (startedByMouse && onPointerDrag != null) turnFor(event) else null
                // A secondary press that may become a turn opens its menu on release, if it didn't move.
                turning = turnDrag != null && !secondaryClick
                downX = event.x
                downY = event.y
                dragX = event.x
                dragY = event.y
                onGestureStart?.invoke(startedByMouse)
                if (secondaryClick && turnDrag == null) onSecondaryClick?.invoke(event.x, event.y)
            }
            MotionEvent.ACTION_UP -> {
                lastUpAt = event.eventTime
                lastUpX = event.x
                lastUpY = event.y
            }
        }
        turnDrag?.let { motion ->
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    if (!turning && hypot(event.x - downX, event.y - downY) > touchSlop) turning = true
                    if (turning) {
                        onPointerDrag?.invoke(motion, (event.x - dragX) / density, (event.y - dragY) / density)
                        dragX = event.x
                        dragY = event.y
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (turning) onPointerDragEnd?.invoke()
                    else if (secondaryClick && event.actionMasked == MotionEvent.ACTION_UP) onSecondaryClick?.invoke(downX, downY)
                    turnDrag = null
                    turning = false
                    secondaryClick = false
                }
            }
            return true
        }
        if (!secondaryClick) return super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) secondaryClick = false
        return true
    }

    /** Takes scrolls from MapLibre, which zooms a whole level per notch and can't pan. */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val zoom = onPointerZoom
        val touchpad = event.isFromTouchpad()
        if (event.actionMasked != MotionEvent.ACTION_SCROLL || zoom == null || !(touchpad || event.isFromSource(InputDevice.SOURCE_CLASS_POINTER))) {
            return super.onGenericMotionEvent(event)
        }
        val vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val horizontal = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
        val input = if (touchpad) ScrollInput.Trackpad else ScrollInput.Wheel
        when (scrollAction(input, pointerGestures)) {
            ScrollAction.Pan -> onPointerPan?.invoke(-horizontal * scrollFactor, vertical * scrollFactor)
            ScrollAction.Zoom -> if (vertical != 0f) {
                val levels = if (input == ScrollInput.Trackpad) trackpadZoomLevels(vertical * scrollFactor / density) else wheelZoomLevels(vertical)
                zoom(levels, event.x, event.y)
            }
        }
        return true
    }
}

/** A trackpad's two-finger scroll, which Android 14 and later sends as one fake finger. */
private fun MotionEvent.isTwoFingerSwipe() =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && classification == MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE

/** ChromeOS sends trackpad scrolls as scroll events from the touchpad, where a wheel's come from a mouse. */
private fun MotionEvent.isFromTouchpad() = isFromSource(InputDevice.SOURCE_TOUCHPAD) || device?.supportsSource(InputDevice.SOURCE_TOUCHPAD) == true

/** The turn or tilt a mouse press starts, or null when it pans or only clicks. */
private fun MapInputView.turnFor(event: MotionEvent): DragMotion? {
    val drag = PointerDrag(
        secondary = event.isButtonPressed(MotionEvent.BUTTON_SECONDARY),
        ctrl = event.metaState and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON) != 0,
        shift = event.metaState and KeyEvent.META_SHIFT_ON != 0,
    )
    return dragMotion(drag, pointerGestures).takeUnless { it == DragMotion.Pan }
}
