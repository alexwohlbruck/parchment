package app.parchment.components.ui

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** A mouse or trackpad is attached. */
fun Context.hasPointerDevice(): Boolean = InputDevice.getDeviceIds().any { id ->
    val device = InputDevice.getDevice(id) ?: return@any false
    !device.isVirtual && (device.supportsSource(InputDevice.SOURCE_MOUSE) || device.supportsSource(InputDevice.SOURCE_TOUCHPAD))
}

/** [hasPointerDevice], updated as devices come and go. */
@Composable
fun rememberHasPointerDevice(): Boolean {
    val context = LocalContext.current
    var attached by remember { mutableStateOf(context.hasPointerDevice()) }
    DisposableEffect(context) {
        val inputManager = context.getSystemService(InputManager::class.java)
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { attached = context.hasPointerDevice() }
            override fun onInputDeviceRemoved(deviceId: Int) { attached = context.hasPointerDevice() }
            override fun onInputDeviceChanged(deviceId: Int) { attached = context.hasPointerDevice() }
        }
        inputManager.registerInputDeviceListener(listener, null)
        onDispose { inputManager.unregisterInputDeviceListener(listener) }
    }
    return attached
}
