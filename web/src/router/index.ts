import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'

import { setUnauthorizedHandler } from '@/lib/api'
import Signin from '@/views/auth/Signin.vue'
import Map from '@/views/Map.vue'

import { AppRoute } from './app-route'
import { installGuards, redirectUnauthorized } from './guards'
import { mapRoute } from './routes/map-routes'
import { settingsRoute } from './routes/settings-routes'

const legalRoute = (path: string, name: AppRoute, doc: string): RouteRecordRaw => ({
  path,
  name,
  component: () => import('@/views/legal/LegalPage.vue'),
  props: { doc },
  meta: { auth: false, hideUI: true },
})

const LEGAL_ROUTES: RouteRecordRaw[] = [
  legalRoute('/privacy', AppRoute.PRIVACY, 'privacy'),
  legalRoute('/terms', AppRoute.TERMS, 'terms'),
  legalRoute('/delete-account', AppRoute.DELETE_ACCOUNT, 'delete-account'),
]

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  // Settings hash navigation is handled inside useSettingsScrollTarget
  // because the same Settings tree is rendered twice in the DOM (dialog
  // + LeftSheet) and Vue Router's `document.querySelector(hash)` would
  // hit the off-screen copy.
  routes: [
    {
      path: '/signin',
      name: AppRoute.SIGNIN,
      component: Signin,
      meta: {
        hideUI: true,
        transition: 'slide',
      },
    },
    {
      path: '/oauth/authorize',
      name: AppRoute.OAUTH_CONSENT,
      component: () => import('@/views/auth/OAuthConsent.vue'),
      meta: {
        auth: true,
        hideUI: true,
      },
    },
    {
      path: '/link',
      name: AppRoute.LINK_WATCH,
      component: () => import('@/views/auth/LinkWatch.vue'),
      meta: {
        auth: true,
        hideUI: true,
      },
    },
    ...LEGAL_ROUTES,
    mapRoute,
    settingsRoute,
    {
      path: '/street/:id',
      name: AppRoute.STREET,
      component: Map,
      meta: {
        auth: true,
        hideUI: true,
      },
    },
    {
      path: '/:pathMatch(.*)*',
      name: AppRoute.NOT_FOUND,
      component: () => import('@/views/NotFound.vue'),
    },
  ],
})

installGuards(router)
setUnauthorizedHandler(() => redirectUnauthorized(router))

export default router
