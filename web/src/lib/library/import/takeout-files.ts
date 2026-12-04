import { strFromU8, unzipSync } from 'fflate'
import type { TakeoutFile } from './google-takeout'

const READABLE = /\.(csv|json)$/i

/** The CSV and JSON files in what the user picked: Takeout zips are opened, loose files read as they are. */
export async function readTakeoutFiles(files: File[]): Promise<TakeoutFile[]> {
  const read = await Promise.all(
    files.map(async (file): Promise<TakeoutFile[]> => {
      if (/\.zip$/i.test(file.name)) {
        const entries = unzipSync(new Uint8Array(await file.arrayBuffer()), {
          filter: entry => READABLE.test(entry.name),
        })
        return Object.entries(entries).map(([path, bytes]) => ({ path, text: strFromU8(bytes) }))
      }
      return READABLE.test(file.name) ? [{ path: file.name, text: await file.text() }] : []
    }),
  )
  return read.flat()
}
