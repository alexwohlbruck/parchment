import { getSeed } from '@/lib/identity/key-storage'
import {
  decryptRouteMetadata,
  decryptRouteBody,
} from '@/lib/identity/library-crypto'
import type { Route, RouteBody } from '@/types/routes.types'
import { stampMetadata } from '@/lib/library/display-metadata'

/**
 * Decrypt a route's metadata envelope (always) and, for user-e2ee routes,
 * its body envelope. Mutates + returns the route. Undecryptable routes still
 * flow into the store; they render with a placeholder title.
 */
export async function hydrateRoute(
  route: Route,
  userId: string | undefined,
): Promise<Route> {
  if (userId) await decryptRoute(route, userId)
  if (!route.name && route.body?.name) route.name = route.body.name
  return route
}

async function decryptRoute(route: Route, userId: string): Promise<void> {
  const seed = await getSeed()
  if (!seed) return

  if (route.metadataEncrypted) {
    try {
      stampMetadata(
        route,
        decryptRouteMetadata({
          envelope: route.metadataEncrypted,
          seed,
          userId,
          routeId: route.id,
        }),
      )
    } catch {
      // wrong seed / tampered / no local seed — leave fields undefined
    }
  }

  // user-e2ee: the cleartext body column is null; decrypt the envelope into
  // `body` so the UI has waypoints + geometry + stats to render.
  if (route.scheme === 'user-e2ee' && route.bodyEncrypted) {
    try {
      route.body = decryptRouteBody<RouteBody>({
        envelope: route.bodyEncrypted,
        seed,
        userId,
        routeId: route.id,
      })
    } catch {
      // leave body null — preview will show "encrypted"
    }
  }
}
