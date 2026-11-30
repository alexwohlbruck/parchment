/**
 * The embed's router, standing in for the app's (`@/router`).
 *
 * The embed is built on its own (vite.embed.config.ts), with `@/router`
 * resolved to this module. Shared code imports the app's router for route
 * names and the odd `router.push`; the app's router module also imports every
 * view of the app, so without this the map would download the whole app,
 * street view and settings included, before drawing a thing.
 *
 * A router with nowhere to go. The map service and the layers it starts are
 * written for the app, and some of them navigate — clicking a place opens its
 * sheet. In the embed there is no sheet, so once the router has made its
 * first navigation (which `isReady()` and anything awaiting it depend on),
 * further navigation is a no-op rather than an error about a route that does
 * not exist here.
 */
import { createMemoryHistory, createRouter } from 'vue-router'

export { AppRoute } from '@/router/app-route'

const router = createRouter({
  history: createMemoryHistory(),
  routes: [{ path: '/:pathMatch(.*)*', component: { render: () => null } }],
})

void router.isReady().then(() => {
  const stay = () => Promise.resolve(undefined)
  router.push = stay as typeof router.push
  router.replace = stay as typeof router.replace
})

export default router
