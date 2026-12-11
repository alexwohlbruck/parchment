import { Elysia, t } from 'elysia'
import { existsSync, readFileSync } from 'fs'
import { resolve } from 'path'

const app = new Elysia({ prefix: '/data' })

// Resolve from the app root (cwd is /app/server in both dev and prod containers)
// rather than __dirname, which sits 2 levels deep in dev (src/controllers) but
// only 1 level deep in the prod bundle (dist), breaking a fixed relative path.
const dataDir = resolve(process.cwd(), 'data')

let timezonesCache: Buffer<ArrayBuffer> | null = null

app.get('/timezones.geojson', () => {
  if (!timezonesCache) {
    timezonesCache = readFileSync(resolve(dataDir, 'timezones.geojson'))
  }
  return new Response(timezonesCache, {
    headers: {
      'Content-Type': 'application/geo+json',
      'Cache-Control': 'public, max-age=604800',
    },
  })
})

let logoSvgCache: Buffer<ArrayBuffer> | null = null

app.get('/logo.svg', () => {
  if (!logoSvgCache) {
    logoSvgCache = readFileSync(resolve(dataDir, 'logo.svg'))
  }
  return new Response(logoSvgCache, {
    headers: {
      'Content-Type': 'image/svg+xml',
      'Cache-Control': 'public, max-age=604800',
    },
  })
})

let logoPngCache: Buffer<ArrayBuffer> | null = null

app.get('/logo.png', () => {
  if (!logoPngCache) {
    logoPngCache = readFileSync(resolve(dataDir, 'logo.png'))
  }
  return new Response(logoPngCache, {
    headers: {
      'Content-Type': 'image/png',
      'Cache-Control': 'public, max-age=604800',
    },
  })
})

const ICON_TYPES = { svg: 'image/svg+xml', png: 'image/png' } as const
const iconCache = new Map<string, Buffer<ArrayBuffer>>()

/** The integration logos clients draw on their tiles, written by `scripts/export-integration-icons.ts`. */
app.get(
  '/integration-icons/:file',
  ({ params, status }) => {
    const match = /^([a-z0-9-]+)\.(svg|png)$/.exec(params.file)
    if (!match) return status(404, { message: 'Not found' })
    const path = resolve(dataDir, 'integration-icons', params.file)
    let body = iconCache.get(path)
    if (!body) {
      if (!existsSync(path)) return status(404, { message: 'Not found' })
      body = readFileSync(path)
      iconCache.set(path, body)
    }
    return new Response(body, {
      headers: {
        'Content-Type': ICON_TYPES[match[2] as keyof typeof ICON_TYPES],
        'Cache-Control': 'public, max-age=604800',
      },
    })
  },
  {
    params: t.Object({ file: t.String({ description: 'A logo slug with `.svg` (a mask path) or `.png` (white, 96 px)' }) }),
    detail: { tags: ['System'], summary: 'An integration logo' },
  },
)

export default app
