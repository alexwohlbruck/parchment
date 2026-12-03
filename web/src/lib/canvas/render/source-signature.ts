/**
 * The serialised form of a source's data, remembered against the object it
 * came from.
 *
 * A canvas can hold megabytes of imported GeoJSON, and it is handed over as
 * the same object on every pass — so serialising it only to find it had not
 * changed was the most expensive thing a render pass did. Marks are rebuilt
 * each pass and miss the cache, but there is little of them.
 */
const dataSignatures = new WeakMap<object, string>()

function dataSignature(data: unknown): string {
  if (typeof data !== 'object' || data === null) return JSON.stringify(data)
  const cached = dataSignatures.get(data)
  if (cached !== undefined) return cached
  const signature = JSON.stringify(data)
  dataSignatures.set(data, signature)
  return signature
}

/**
 * A source spec split in two, because the halves cost different things to
 * act on: everything but the data, which can only be changed by rebuilding
 * the source, and the data itself, which a live source will take in place.
 */
export interface SourceSignature {
  shape: string
  data: string
}

export function sourceSignature(
  spec: Record<string, unknown>,
): SourceSignature {
  const { data, ...shape } = spec
  return { shape: JSON.stringify(shape), data: dataSignature(data) }
}
