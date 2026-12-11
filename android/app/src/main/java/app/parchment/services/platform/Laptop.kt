package app.parchment.services.platform

import android.content.Context
import android.content.pm.PackageManager

/** A Chromebook, Googlebook or other Android laptop: the platform says it's a PC. */
fun Context.isLaptop(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_PC)
