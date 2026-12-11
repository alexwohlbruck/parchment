const VIBRATION_MS = { light: 10, medium: 20, heavy: 35 } as const

/** A short vibration where the browser supports it. */
export function hapticImpact(style: keyof typeof VIBRATION_MS = 'medium'): void {
  navigator.vibrate?.(VIBRATION_MS[style])
}
