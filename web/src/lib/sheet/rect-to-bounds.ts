export function rectToBounds(rect: {
  left: number
  top: number
  width: number
  height: number
}): { x: number; y: number; width: number; height: number } {
  return { x: rect.left, y: rect.top, width: rect.width, height: rect.height }
}
