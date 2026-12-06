/**
 * The pin the web drops on the open place, MapLibre's default marker in
 * `SELECTED_MARKER_COLOR`, rasterised for the native sprites.
 */
import { Window } from 'happy-dom'
import sharp from 'sharp'
import { SELECTED_MARKER_COLOR } from '@/lib/map-marker/marker-paint'

export const SELECTED_PIN_IMAGE = 'selected-poi'

async function markerSvg(): Promise<string> {
  const window = new Window()
  Object.assign(globalThis, { window, document: window.document })
  try {
    const { Marker } = await import('maplibre-gl')
    const svg = new Marker({ color: SELECTED_MARKER_COLOR }).getElement().firstElementChild!
    svg.setAttribute('xmlns', 'http://www.w3.org/2000/svg')
    return svg.outerHTML
  } finally {
    await window.happyDOM.close()
    delete (globalThis as any).window
    delete (globalThis as any).document
  }
}

/** The pin at each ratio. Its tip is the shadow's centre, 34.8 px down its 41. */
export async function selectedPinImages(ratios: number[]) {
  const svg = Buffer.from(await markerSvg())
  return Promise.all(ratios.map(async ratio => {
    const { data, info } = await sharp(svg, { density: 72 * ratio }).ensureAlpha().raw().toBuffer({ resolveWithObject: true })
    return {
      name: SELECTED_PIN_IMAGE,
      width: info.width,
      height: info.height,
      data: new Uint8Array(data),
      meta: { pixelRatio: ratio, sdf: false },
    }
  }))
}
