/**
 * Writes the integration logos the server serves at `/data/integration-icons/<slug>.{svg,png}`, from the web's
 * `simple-icons` dependency, so no client bundles brand glyphs. The SVG is the bare 24×24 path, for the web to use as a
 * mask; the PNG is the same path in white at 96 px, for the apps to tint as a template image.
 *
 *   bun scripts/export-integration-icons.ts
 *
 * Integrations name their slug in `integration-definitions.ts` (`icon`). Add a slug here to ship a new logo.
 */
import { mkdirSync, writeFileSync } from 'fs'
import { resolve } from 'path'
import sharp from '../web/node_modules/sharp'
import * as icons from '../web/node_modules/simple-icons'

const SLUGS = [
  'esri', 'foursquare', 'googlemaps', 'mapbox', 'mapillary', 'nasa', 'openstreetmap',
  'tripadvisor', 'wikidata', 'wikimediacommons', 'wikipedia', 'yelp',
]
const PNG_SIZE = 96

const out = resolve(import.meta.dir, '../server/data/integration-icons')
mkdirSync(out, { recursive: true })

const all = Object.values(icons).filter((icon): icon is icons.SimpleIcon => typeof icon === 'object' && 'slug' in icon)
for (const slug of SLUGS) {
  const icon = all.find(candidate => candidate.slug === slug)
  if (!icon) throw new Error(`simple-icons has no ${slug}`)
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path d="${icon.path}"/></svg>\n`
  writeFileSync(resolve(out, `${slug}.svg`), svg)
  const white = svg.replace('<path ', '<path fill="#fff" ')
  writeFileSync(resolve(out, `${slug}.png`), await sharp(Buffer.from(white), { density: (72 * PNG_SIZE) / 24 }).resize(PNG_SIZE, PNG_SIZE).png().toBuffer())
}
console.log(`Wrote ${SLUGS.length} logos to ${out}`)
