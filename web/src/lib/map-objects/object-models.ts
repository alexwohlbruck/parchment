import type { GlbModel } from '@/lib/map-objects/glb.mjs'

/** The suffix `build-3d-objects.mjs` puts on every cheap variant. */
export const FAR_SUFFIX = '-far'

/** The model a far variant stands in for; any other name is its own. */
export const nearOf = (model: string) =>
  model.endsWith(FAR_SUFFIX) ? model.slice(0, -FAR_SUFFIX.length) : model

/** Metres an object must stand to close in the ground round it: a tree does, a bollard does not. */
export const OCCLUDING_HEIGHT = 2.5

/** How much darker the bottom of a crown is than its top. */
const CROWN_OCCLUSION = 0.18

/**
 * The model a batch casts its shadow with: the far variant, since the mask is too
 * coarse to show more. Not for stretched batches, whose scale is set by their own model's length.
 */
export function shadowModel(batch: { model: string; stretched: boolean }, models: { has(name: string): boolean }): string {
  const far = `${batch.model}${FAR_SUFFIX}`
  return !batch.stretched && models.has(far) ? far : batch.model
}

/** The widest horizontal extent of a model, in its own units. */
export function modelWidth(model: GlbModel): number {
  let width = 0
  for (const p of model.primitives)
    for (let i = 0; i < p.position.length; i += 3)
      width = Math.max(width, 2 * Math.abs(p.position[i]), 2 * Math.abs(p.position[i + 2]))
  return width
}

const CANOPY = new Set(['foliage', 'needles', 'frond', 'shrub', 'twigs', 'blossom'])

/** Roles light passes through, left out of the shadows: a leafless crown is mostly sky. */
export const SHEER = new Set(['twigs'])

/** A model's extent along x, in its own units. */
export function modelLength(model: GlbModel): number {
  let length = 0
  for (const p of model.primitives)
    for (let i = 0; i < p.position.length; i += 3) length = Math.max(length, 2 * Math.abs(p.position[i]))
  return length
}

/** A crown's y bounds, so its underside can be shaded; nothing else is. */
export function crownOcclusion(role: string, position: Float32Array): [number, number, number] {
  if (!CANOPY.has(role)) return [0, 1, 0]
  let low = Infinity
  let high = -Infinity
  for (let i = 1; i < position.length; i += 3) {
    low = Math.min(low, position[i])
    high = Math.max(high, position[i])
  }
  return [low, high, CROWN_OCCLUSION]
}
