/**
 * Packs images into one sprite sheet. Shared by `build-sprite.mjs` and
 * `export-map-styles.ts`, so both sheets are laid out the same way.
 */
import sharp from 'sharp'
import ShelfPack from '@mapbox/shelf-pack'

/**
 * @typedef {{ name: string, width: number, height: number, data: Uint8Array, meta?: object }} SpriteImage
 * `data` is RGBA, written to the sheet as-is; `meta` is copied into the image's manifest entry.
 */

/**
 * Pack in the given order. shelf-pack grows the sheet as needed; a power-of-two
 * width keeps the texture friendly to older GL drivers.
 *
 * @param {SpriteImage[]} images
 * @returns {{ width: number, height: number, data: Buffer, manifest: Record<string, object> }}
 */
export function packSprite(images) {
  const packer = new ShelfPack(1, 1, { autoResize: true })
  const placed = images.map(image => {
    const bin = packer.packOne(image.width, image.height, image.name)
    return { ...image, x: bin.x, y: bin.y }
  })

  const width = packer.w
  const height = packer.h
  // White and transparent, so an SDF's RGB reads white wherever it lands.
  const data = Buffer.alloc(width * height * 4, 255)
  for (let i = 3; i < data.length; i += 4) data[i] = 0

  const manifest = {}
  for (const image of placed) {
    for (let y = 0; y < image.height; y++) {
      const src = y * image.width * 4
      data.set(image.data.subarray(src, src + image.width * 4), ((image.y + y) * width + image.x) * 4)
    }
    manifest[image.name] = { x: image.x, y: image.y, width: image.width, height: image.height, ...image.meta }
  }
  return { width, height, data, manifest }
}

/** An alpha-only distance field as RGBA: white, with the field in alpha. */
export function sdfToRgba(sdf) {
  const rgba = Buffer.alloc(sdf.length * 4, 255)
  for (let i = 0; i < sdf.length; i++) rgba[i * 4 + 3] = sdf[i]
  return rgba
}

/** @param {{ width: number, height: number, data: Uint8Array }} sheet */
export function spritePng(sheet) {
  return sharp(sheet.data, { raw: { width: sheet.width, height: sheet.height, channels: 4 } })
    .png({ compressionLevel: 9 })
    .toBuffer()
}
