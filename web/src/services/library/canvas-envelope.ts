import { getSeed } from '@/lib/identity/key-storage'
import {
  decryptCanvasMetadata,
  decryptCanvasBody,
} from '@/lib/identity/library-crypto'
import { emptyCanvasBody } from '@/lib/canvas/canvas-body'
import { type Canvas, type CanvasBody } from '@/types/canvas.types'
import { stampMetadata } from '@/lib/library/display-metadata'

/**
 * Fill in a canvas's display fields and body.
 *
 * A server-key canvas already carries them, so this is a no-op; a user-e2ee
 * one has to be decrypted. One that won't decrypt still flows into the store,
 * flagged, so it renders with a placeholder rather than vanishing.
 */
export async function hydrateCanvas(
  canvas: Canvas,
  userId: string | undefined,
): Promise<Canvas> {
  if (canvas.scheme === 'server-key') {
    if (!canvas.body) canvas.body = emptyCanvasBody()
    return canvas
  }
  if (!userId) return canvas
  const seed = await getSeed()
  if (!seed) {
    canvas.undecryptable = true
    return canvas
  }

  if (canvas.metadataEncrypted) {
    try {
      stampMetadata(
        canvas,
        decryptCanvasMetadata({
          envelope: canvas.metadataEncrypted,
          seed,
          userId,
          canvasId: canvas.id,
        }),
      )
    } catch {
      canvas.undecryptable = true
    }
  }

  if (canvas.bodyEncrypted) {
    try {
      canvas.body = decryptCanvasBody<CanvasBody>({
        envelope: canvas.bodyEncrypted,
        seed,
        userId,
        canvasId: canvas.id,
      })
    } catch {
      canvas.undecryptable = true
    }
  }

  if (!canvas.body) canvas.body = emptyCanvasBody()
  return canvas
}
