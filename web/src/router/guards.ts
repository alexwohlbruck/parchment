import type { Router } from 'vue-router'

import { useAuthStore } from '@/stores/auth.store'
import { isChunkLoadError } from '@/lib/network-errors'
import { formatLinkPath } from '@/lib/links/link-format'

import { AppRoute } from './app-route'

export function installGuards(router: Router) {
  router.beforeEach(async (to, from) => {
    const formatted = formatLinkPath(to.fullPath)
    if (formatted) return formatted
    const authStore = useAuthStore()
    // The offline fallback is a dead end to return to after signing in — it
    // only makes sense alongside the route that failed.
    if (to.name !== AppRoute.SIGNIN && to.name !== AppRoute.OFFLINE) {
      authStore.stashPath(to.fullPath)
    }
    if (to.meta.auth) {
      // Wait for current user response (or timeout) so we don't block forever
      if (authStore.me === undefined) {
        try {
          await authStore.authenticatedUserPromise
        } catch {
          // Timeout or network error – treat as not authenticated
        }
      }
      if (!authStore.me)
        return {
          name: AppRoute.SIGNIN,
        }
    }
  })

  // A lazily-loaded view whose chunk can't be fetched would otherwise abort
  // the navigation and leave the previous view on screen with no explanation.
  // Land on the offline fallback instead, remembering where the user was
  // headed so it can retry.
  router.onError((error, to) => {
    if (!isChunkLoadError(error)) return
    console.warn('[router] view failed to load', to.fullPath, error)
    router.replace({ name: AppRoute.OFFLINE, query: { from: to.fullPath } })
  })
}

/** Sends a 401 on a protected page to sign in. */
export function redirectUnauthorized(router: Router) {
  // Read the route off the URL: on a cold load the router hasn't settled yet.
  const onPublicPage = router.resolve(window.location.pathname).meta.auth === false
  if (!onPublicPage) router.push({ name: AppRoute.SIGNIN })
}
