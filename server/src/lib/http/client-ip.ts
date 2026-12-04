export interface SocketServer {
  requestIP(request: Request): { address: string } | null
}

function trustedProxyHops() {
  const hops = Number(process.env.TRUSTED_PROXY_HOPS ?? 1)
  return Number.isInteger(hops) && hops >= 0 ? hops : 1
}

/**
 * The client address as seen by the outermost trusted proxy. Entries left of
 * that are client-supplied, so anything keyed on them can be spoofed.
 */
export function clientIp(
  request: Request,
  socketIp?: string,
  hops = trustedProxyHops(),
): string {
  const forwarded = request.headers
    .get('x-forwarded-for')
    ?.split(',')
    .map((part) => part.trim())
    .filter(Boolean)
  if (hops > 0 && forwarded?.length) {
    return forwarded[Math.max(0, forwarded.length - hops)]!
  }
  return socketIp ?? 'unknown'
}

export const requestIp = ({ request, server }: { request: Request; server?: SocketServer | null }) =>
  clientIp(request, server?.requestIP(request)?.address)
