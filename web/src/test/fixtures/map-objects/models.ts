import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { parseGlb } from '@/lib/map-objects/glb.mjs'

export const MODELS = resolve(__dirname, '../../../../public/models')

export function load(name: string) {
  const bytes = readFileSync(resolve(MODELS, `${name}.glb`))
  return parseGlb(
    bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer,
  )
}
