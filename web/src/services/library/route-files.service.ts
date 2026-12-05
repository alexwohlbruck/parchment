/** Routes in and out of GPX and KML files. */

import { toast } from '@/lib/toast'
import { translate as t } from '@/lib/i18n'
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
  await saveFile(blob, geoFilename(route.name || t('library.routeBuilder.defaultName'), 'gpx'))
}

/** The track in a picked file, or null after telling the user why there isn't one. */
export async function readRouteFile(file: File): Promise<ImportedTrack | null> {
  try {
    const { collection } = await importGeoFile(file)
    const track = trackFromCollection(collection, file.name.replace(/\.[^.]+$/, ''))
    if (!track) toast.error(t('library.routeImport.noTrack'))
    return track
  } catch (error) {
    toast.error(
      t(error instanceof GeoImportError ? 'library.routeImport.unreadable' : 'library.routeImport.failed'),
      { cause: error },
    )
    return null
  }
}
