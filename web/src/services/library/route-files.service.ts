/** Routes in and out of GPX and KML files. */

import { toast } from '@/lib/toast'
import { saveFile } from '@/lib/platform/file-save'
import { GEO_FORMATS, geoFilename } from '@/lib/geo-file/geo-format'
import { GeoImportError, importGeoFile } from '@/lib/geo-file/geo-read'
import { routeGpx } from '@/lib/library/route-gpx'
import { trackFromCollection, type ImportedTrack } from '@/lib/library/route-import'
import type { RouteBody, RouteMode } from '@/types/routes.types'

export async function exportRouteGpx(route: {
  name: string
  description?: string
  mode: RouteMode
  body: RouteBody
}): Promise<void> {
  const blob = new Blob([routeGpx(route)], { type: GEO_FORMATS.gpx.mime })
  await saveFile(blob, geoFilename(route.name || 'Route', 'gpx'))
}

/** The track in a picked file, or null after telling the user why there isn't one. */
export async function readRouteFile(file: File): Promise<ImportedTrack | null> {
  try {
    const { collection } = await importGeoFile(file)
    const track = trackFromCollection(collection, file.name.replace(/\.[^.]+$/, ''))
    if (!track) toast.error('That file has no track to follow')
    return track
  } catch (error) {
    toast.error(
      error instanceof GeoImportError ? 'Couldn’t read that file' : 'Couldn’t open that file',
      { cause: error },
    )
    return null
  }
}
