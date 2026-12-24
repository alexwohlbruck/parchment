const LONG_PRESS_MS = 500
const MOVE_TOLERANCE_PX = 10

/**
 * Calls back with the element-relative point of a one-finger touch held still
 * for half a second, since touch browsers fire no `contextmenu` on a map
 * canvas. Returns the teardown.
 */
export function watchLongPress(
  element: HTMLElement,
  onLongPress: (point: { x: number; y: number }) => void,
): () => void {
  let timer: ReturnType<typeof setTimeout> | null = null
  let start: { x: number; y: number } | null = null

  const clear = () => {
    if (timer) clearTimeout(timer)
    timer = null
    start = null
  }

  const onStart = (event: TouchEvent) => {
    clear()
    if (event.touches.length !== 1) return
    const touch = event.touches[0]
    start = { x: touch.clientX, y: touch.clientY }
    timer = setTimeout(() => {
      if (!start) return
      const rect = element.getBoundingClientRect()
      onLongPress({ x: start.x - rect.left, y: start.y - rect.top })
      timer = null
    }, LONG_PRESS_MS)
  }

  const onMove = (event: TouchEvent) => {
    if (!timer || !start) return
    const touch = event.touches[0]
    if (Math.hypot(touch.clientX - start.x, touch.clientY - start.y) > MOVE_TOLERANCE_PX) clear()
  }

  const suppressMenu = (event: Event) => event.preventDefault()

  element.addEventListener('contextmenu', suppressMenu)
  element.addEventListener('touchstart', onStart)
  element.addEventListener('touchmove', onMove)
  element.addEventListener('touchend', clear)
  element.addEventListener('touchcancel', clear)

  return () => {
    clear()
    element.removeEventListener('contextmenu', suppressMenu)
    element.removeEventListener('touchstart', onStart)
    element.removeEventListener('touchmove', onMove)
    element.removeEventListener('touchend', clear)
    element.removeEventListener('touchcancel', clear)
  }
}
