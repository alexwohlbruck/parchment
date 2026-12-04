export function clamp(n: number, lo: number, hi: number): number {
  return Math.min(hi, Math.max(lo, n))
}

export const toRad = (degrees: number) => (degrees * Math.PI) / 180
export const toDeg = (radians: number) => (radians * 180) / Math.PI
