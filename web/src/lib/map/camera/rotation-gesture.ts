interface CameraEvents {
  on(type: 'rotateend' | 'moveend', listener: (event: { originalEvent?: unknown }) => void): unknown
}

/**
 * Calls `onSettled` once a user's rotation gesture has come to rest, after any
 * release momentum. Snapping at `rotateend` instead loses to the momentum ease,
 * which starts right after it and cancels the snap.
 */
export function onRotationGestureSettled(map: CameraEvents, onSettled: () => void) {
  let rotatedByUser = false
  map.on('rotateend', event => {
    if (event?.originalEvent) rotatedByUser = true
  })
  map.on('moveend', () => {
    if (!rotatedByUser) return
    rotatedByUser = false
    onSettled()
  })
}
