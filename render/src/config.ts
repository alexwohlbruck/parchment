import { availableParallelism } from 'node:os'

const env = process.env
const number = (name: string, fallback: number) => (env[name] ? Number(env[name]) : fallback)
const GB = 1024 ** 3
const MB = 1024 ** 2

export const config = {
  port: number('PORT', 5002),
  /** Set it to the container's CPU cap: inside a capped container the host's count is reported. */
  workers: number('RENDER_WORKERS', availableParallelism()),
  /** The web origin serving `/styles/v1`, fonts and sprites. */
  assetsOrigin: env.ASSETS_ORIGIN ?? 'https://map.parchment.app',
  /** Read `manifest.json` and the watch styles from this export rather than the web origin. */
  stylesDir: env.STYLES_DIR || undefined,
  tilesOrigin: env.TILES_ORIGIN ?? 'http://barrelman:5001/tiles',
  tilesKey: env.BARRELMAN_API_KEY ?? '',
  /** Bump after a Barrelman import so every tile re-renders. */
  dataEpoch: env.RENDER_DATA_EPOCH ?? '1',
  cacheDir: env.CACHE_DIR ?? '/cache',
  cacheMaxBytes: number('CACHE_MAX_GB', 40) * GB,
  workerSourceCacheBytes: number('WORKER_SOURCE_CACHE_MB', 96) * MB,
  /** Tiles per side rendered in one pass. */
  metatile: number('RENDER_METATILE', 2),
  /** Points of map rendered around a metatile and cropped off. */
  buffer: number('RENDER_BUFFER', 64),
  queueMax: number('RENDER_QUEUE_MAX', 256),
  stylePollMs: number('STYLE_POLL_S', 300) * 1000,
  sourceTimeoutMs: number('SOURCE_TIMEOUT_S', 15) * 1000,
  renderTimeoutMs: number('RENDER_TIMEOUT_S', 30) * 1000,
  webpQuality: 90,
}
