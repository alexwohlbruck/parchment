package app.parchment.services.platform

import android.content.Context
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.view.InputDevice

/** A Chromebook, Googlebook or other Android laptop: the platform says it's a PC. */
fun Context.isLaptop(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PC)

/** ChromeOS runs Android apps in ARC, which declares one of these features. */
fun Context.isChromeOs(): Boolean =
    packageManager.hasSystemFeature("org.chromium.arc") || packageManager.hasSystemFeature("org.chromium.arc.device_management")

/** Whether a mouse or touchpad is connected and enabled; touchscreens and styluses don't count. */
fun InputManager.hasFinePointer(): Boolean = inputDeviceIds.any { id ->
    val device = getInputDevice(id) ?: return@any false
    device.isEnabled && !device.isVirtual && (device.supportsSource(InputDevice.SOURCE_MOUSE) || device.supportsSource(InputDevice.SOURCE_TOUCHPAD))
}
