import { GeoImportError, parseGeoData, type GeoImportResult } from '@/lib/geo-file/geo-read'

/** Fetches a URL and parses it, taking the format from the URL's own extension. */
export async function importGeoUrl(
  target: string,
): Promise<{ filename: string; result: GeoImportResult }> {
  const response = await fetch(target)
  if (!response.ok) throw new GeoImportError('failed')
  const text = await response.text()
  const filename = target.split('/').pop()?.split('?')[0] || 'data.geojson'
  return { filename, result: parseGeoData(text, filename) }
}
