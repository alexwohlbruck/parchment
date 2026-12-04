/** The public link to a shared canvas. */
export function canvasShareUrl(token: string, origin = window.location.origin): string {
  return `${origin}/c/${token}`
}
