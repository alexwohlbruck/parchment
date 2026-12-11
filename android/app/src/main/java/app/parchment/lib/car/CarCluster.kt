package app.parchment.lib.car

import app.parchment.lib.guidance.CameraMode

// The instrument cluster's map (14h-c): the route and the puck, flat, at a steady low rate.

/** The cluster draws 30 frames a second while following and only on change when still, at the battery tier. */
const val CLUSTER_FPS = 30

/** The cluster's flat camera for the phone's camera setting: north-up stays, anything else is heading-up. */
fun clusterCameraMode(setting: CameraMode): CameraMode = if (setting == CameraMode.NorthUp) CameraMode.NorthUp else CameraMode.HeadingUp
