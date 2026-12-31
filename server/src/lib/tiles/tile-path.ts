const TILE_COORD_RE = /^\d{1,10}$/
const SOURCE_NAME_RE = /^[a-z0-9_-]{1,64}$/i

export const isTileCoord = (...values: string[]) => values.every((v) => TILE_COORD_RE.test(v))
export const isSourceName = (...values: string[]) => values.every((v) => SOURCE_NAME_RE.test(v))

/** One tile source, or a few joined by commas, which Barrelman answers as one tile. */
export const isTileSource = (source: string) => {
  const names = source.split(',')
  return names.length <= 8 && isSourceName(...names)
}

/** A Photorealistic 3D Tiles path: the root tileset, or a tileset or glTF under a dataset. */
export const isGoogle3dPath = (path: string) =>
  /^(root\.json|datasets\/[\w-]+\/files\/[\w.-]+\.(json|glb))$/.test(path)

/** A landmark model file: a slug, its 12-digit content hash, `.glb`. */
export const isLandmarkModelFile = (file: string) =>
  /^[a-z0-9]+(-[a-z0-9]+)*\.[0-9a-f]{12}\.glb$/.test(file)

/** The pack of small object models: a 12-digit content hash, `.pack`. */
export const isObjectModelFile = (file: string) => /^objects\.[0-9a-f]{12}\.pack$/.test(file)

/** A flag picture, by ISO 3166 code or Wikidata id, or the list of whom to credit for them. */
export const isObjectFlagFile = (file: string) => /^(credits|[A-Z0-9-]{2,12})$/.test(file)

/** A precomputed bridge mesh, named by its sha256. */
export const isBridgeModelFile = (file: string) => /^[0-9a-f]{64}\.brm$/.test(file)

/** Only pyramid content (`.json`, `.mvt`), and never a path escape. */
export const isPortolanPath = (path: string) =>
  !path.includes('..') && /^[\w\-.~/]+\.(json|mvt)$/.test(path)
