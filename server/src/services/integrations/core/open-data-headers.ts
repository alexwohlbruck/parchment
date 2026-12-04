const packageJson = require('../../../../package.json')

// OSM and Wikimedia usage policies require an identifying User-Agent and Referer.
export function openDataHeaders(): Record<string, string> {
  const serverOrigin = process.env.SERVER_ORIGIN!

  return {
    'User-Agent': `Parchment/${packageJson.version} (https://github.com/alexwohlbruck/parchment)`,
    'Referer': serverOrigin,
  }
}
