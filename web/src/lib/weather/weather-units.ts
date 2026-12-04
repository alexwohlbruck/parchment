const COMPASS_POINTS = [
  'N',
  'NNE',
  'NE',
  'ENE',
  'E',
  'ESE',
  'SE',
  'SSE',
  'S',
  'SSW',
  'SW',
  'WSW',
  'W',
  'WNW',
  'NW',
  'NNW',
]

/** Whole degrees for display: Celsius as given, or converted to Fahrenheit. */
export function displayTemperature(celsius: number, imperial: boolean): number {
  return imperial ? Math.round((celsius * 9) / 5 + 32) : Math.round(celsius)
}

/** Metres per second as whole mph or km/h. */
export function displayWindSpeed(
  metersPerSecond: number,
  imperial: boolean,
): number {
  return Math.round(metersPerSecond * (imperial ? 2.237 : 3.6))
}

/** Metres as miles or km: whole from 10 up, one decimal below. */
export function displayVisibility(
  meters: number,
  imperial: boolean,
): number | string {
  const value = meters / (imperial ? 1609.34 : 1000)
  return value >= 10 ? Math.round(value) : value.toFixed(1)
}

export function compassPoint(degrees: number): string {
  return COMPASS_POINTS[Math.round(degrees / 22.5) % 16]
}
