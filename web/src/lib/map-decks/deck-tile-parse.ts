/** A profile served as decimetres joined by commas, in metres. */
export function parseProfile(text: unknown): number[] {
  return typeof text === 'string' && text ? text.split(',').map(v => Number(v) / 10) : []
}

/** A served deck's exact samples: the first as lng,lat and each after as a step from the last, in 1e-7 degrees. */
export function parseLine(text: unknown): Array<[number, number]> {
  if (typeof text !== 'string' || !text) return []
  let [x, y] = [0, 0]
  return text.split(';').map(pair => {
    const [dx, dy] = pair.split(',').map(Number)
    ;[x, y] = [x + dx, y + dy]
    return [x / 1e7, y / 1e7] as [number, number]
  })
}
