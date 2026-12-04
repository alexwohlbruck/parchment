/**
 * The page that frames this one, and how to tell it things.
 *
 * Its origin is the referrer's, if it is one we answer to (`EMBED_ORIGINS`);
 * otherwise nobody is told anything.
 */
import { EMBED_CHANNEL, EMBED_ORIGINS, type EmbedEvent } from './protocol'

export const hostOrigin = (() => {
  try {
    const origin = new URL(document.referrer).origin
    return EMBED_ORIGINS.includes(origin) ? origin : null
  } catch {
    return null
  }
})()

export function sendToHost(event: EmbedEvent) {
  if (!hostOrigin || window.parent === window) return
  window.parent.postMessage({ ...event, channel: EMBED_CHANNEL }, hostOrigin)
}

type Command = import('./protocol').EmbedCommand
const handlers = new Set<(cmd: Command) => void>()
let listening = false

/** Commands the host sends this frame (a component's `live-data`, say). */
export function onHostCommand(handler: (cmd: Command) => void) {
  handlers.add(handler)
  if (!listening) {
    listening = true
    window.addEventListener('message', (e) => {
      if (!hostOrigin || e.origin !== hostOrigin || e.data?.channel !== EMBED_CHANNEL) return
      for (const h of handlers) h(e.data as Command)
    })
  }
  return () => handlers.delete(handler)
}
