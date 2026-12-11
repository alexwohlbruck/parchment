package app.parchment.lib.guidance

// From the web's lib/guidance/camera-gesture.ts. Whether a move is the user's is the map view's to say.

enum class CameraState { Following, Free, Overview }

/** A pan, zoom, rotate or pitch breaks out of following; overview stays put until resumed. */
fun stateAfterGesture(state: CameraState): CameraState =
    if (state == CameraState.Following) CameraState.Free else state
