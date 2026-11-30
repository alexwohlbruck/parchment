import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'

import Signin from '@/views/auth/Signin.vue'
import Map from '@/views/Map.vue'
import Directions from '@/views/directions/Directions.vue'
import TripDetail from '@/views/directions/TripDetail.vue'
import Place from '@/views/place/Place.vue'
import Settings from '@/views/settings/Settings.vue'
import Account from '@/views/settings/pages/Account.vue'
import Behavior from '@/views/settings/pages/Behavior.vue'
import Appearance from '@/views/settings/pages/appearance/Appearance.vue'
import Users from '@/views/settings/pages/Users.vue'
import Library from '@/views/library/Library.vue'
import Collection from '@/views/library/collections/Collection.vue'
import NotFound from '@/views/NotFound.vue'
import OfflineView from '@/views/OfflineView.vue'
import Collections from '@/views/library/collections/Collections.vue'
import Layers from '@/views/library/layers/Layers.vue'
import Integrations from '@/views/settings/pages/Integrations.vue'
import Lookout from '@/views/lookout/Lookout.vue'

import { useAuthStore } from '@/stores/auth.store'
import { isChunkLoadError } from '@/lib/network-errors'
import type { SheetMeta } from '@/types/app.types'

export enum AppRoute {
  OFFLINE = 'offline',
  SIGNIN = 'signin',
  OAUTH_CONSENT = 'oauth-consent',
  MAP = 'map',
  PLACE = 'place',
  PLACE_PROVIDER = 'place-provider',
  PLACE_LOCATION = 'place-location',
  PLACE_COORDS = 'place-coords',
  MY_LOCATION = 'my-location',
  STREET = 'street',
  DIRECTIONS = 'directions',
  TRIP = 'trip',
  GUIDANCE = 'guidance',
  ROUTE_PREVIEW = 'route-preview',
  SEARCH_RESULTS = 'search-results',
  ASK = 'ask',
  CONNECT_OPENROUTER = 'connect-openrouter',
  LIBRARY = 'library',
  LIBRARY_COLLECTIONS = 'library-collections',
  LIBRARY_ROUTES = 'library-routes',
  LIBRARY_LAYERS = 'library-layers',
  LIBRARY_CANVASES = 'library-canvases',
  LIBRARY_ARCHIVE = 'library-archive',
  LAYER_EDITOR_NEW = 'layer-editor-new',
  LAYER_EDITOR = 'layer-editor',
  CANVAS_EDITOR = 'canvas-editor',
  CANVAS_PUBLIC = 'canvas-public',
  COLLECTION_PUBLIC = 'collection-public',
  COLLECTION = 'collection',
  ROUTE_BUILDER = 'route-builder',
  ROUTE_BUILDER_EDIT = 'route-builder-edit',
  ROUTE_DETAIL = 'route-detail',
  SETTINGS = 'settings',
  ACCOUNT = 'account',
  BEHAVIOR = 'behavior',
  APPEARANCE = 'appearance',
  USERS = 'users',
  USER_DETAIL = 'user-detail',
  ROLES = 'roles',
  ROLE_DETAIL = 'role-detail',
  PERMISSIONS_PAGE = 'permissions',
  PERMISSION_DETAIL = 'permission-detail',
  NAVIGATION_SETTINGS = 'navigation',
  ASK_SETTINGS = 'ask-settings',
  INTEGRATIONS = 'integrations',
  SYSTEM_INTEGRATIONS = 'system-integrations',
  DEVELOPER = 'developer',
  NOTE = 'note',
  NOTE_CREATE = 'note-create',
  QUICK_EDIT_NEW = 'quick-edit-new',
  QUICK_EDIT_ELEMENT = 'quick-edit-element',
  LOOKOUT = 'lookout',
  FRIEND_DETAIL = 'friend-detail',
  TRACKER_DETAIL = 'tracker-detail',
  TRANSIT_ROUTE = 'transit-route',
  DASHBOARD = 'dashboard',
  TIMELINE = 'timeline',
  OFFLINE_MAPS = 'offline-maps',
  OFFLINE_MAPS_NEW = 'offline-maps-new',
  OFFLINE_MAPS_EDIT = 'offline-maps-edit',
  MAP_STYLE_NEW = 'map-style-new',
  MAP_STYLE_EDITOR = 'map-style-editor',
  NOT_FOUND = 'not-found',
}

// Dev-only. `import.meta.env.DEV` is statically replaced, so production builds
// drop this route and everything it reaches (`@/dev/gpx-simulator`, the
// impersonation controls). See `@/dev/gpx-simulator/index.ts`.
const DEV_ROUTES: RouteRecordRaw[] = import.meta.env.DEV
  ? [
      {
        path: '/settings/developer',
        name: AppRoute.DEVELOPER,
        component: () => import('@/views/settings/pages/Developer.vue'),
      },
    ]
  : []

// Opening the sheet past half shouldn't shrink the square that frames the area.
const OFFLINE_AREA_SHEET: SheetMeta = { maxObstructingSnapIndex: 1 }

function keepDefaultView(to, from) {
  if (from.matched.length) {
    to.matched[0].components.default = from.matched[0].components.default
  }
}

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
      path: '/',
      name: AppRoute.MAP,
      component: Map,
      meta: {
        transition: 'slide',
        // Gates the whole map subtree — children inherit it through the
        // merged `to.meta`. Signed-out visitors used to be bounced here by a
        // side effect instead: App.vue fetches configured integrations on
        // mount for every visitor, that request 401'd, and the global 401
        // interceptor in lib/api.ts pushed them to /signin. Once the endpoint
        // became public (as its contract always said it was), that accident
        // stopped firing, so the redirect is declared properly here.
        auth: true,
      },
      children: [
        {
          path: '/offline',
          name: AppRoute.OFFLINE,
          component: OfflineView,
        },
        {
          path: '/dashboard',
          name: AppRoute.DASHBOARD,
          component: () => import('@/views/Dashboard.vue'),
          meta: {
            auth: true,
          },
        },
        {
          path: '/directions',
          name: AppRoute.DIRECTIONS,
          component: Directions,
        },
        {
          path: '/search',
          name: AppRoute.SEARCH_RESULTS,
          component: () => import('@/views/search/Search.vue'),
          props: route => ({
            query: route.query.q,
            categoryId: route.query.categoryId,
            categoryName: route.query.categoryName,
            overpassQuery: route.query.overpassQuery,
          }),
        },
        {
          path: '/connect/openrouter',
          name: AppRoute.CONNECT_OPENROUTER,
          component: () => import('@/views/ask/ConnectOpenRouter.vue'),
        },
        {
          path: '/ask',
          name: AppRoute.ASK,
          component: () => import('@/views/ask/Ask.vue'),
          props: route => ({
            question: route.query.q,
            skill: route.query.skill,
            placeId: route.query.place,
            placeName: route.query.name,
            lat: route.query.lat,
            lng: route.query.lng,
            thread: route.query.thread,
          }),
        },
        {
          path: '/directions/trip/:id',
          name: AppRoute.TRIP,
          component: TripDetail,
          props: true,
        },
        {
          path: '/navigate',
          name: AppRoute.GUIDANCE,
          component: () => import('@/views/guidance/Guidance.vue'),
          // Guidance takes over the whole screen: no rail, sheet or map chrome.
          meta: { immersive: true },
        },
        {
          path: '/navigate/preview',
          name: AppRoute.ROUTE_PREVIEW,
          component: () => import('@/views/guidance/RoutePreview.vue'),
          meta: { immersive: true },
        },
        {
          path: '/place/:type/:id',
          name: AppRoute.PLACE,
          component: Place,
        },
        {
          path: '/place/provider/:provider/:placeId',
          name: AppRoute.PLACE_PROVIDER,
          component: Place,
        },
        {
          path: '/place/location/:name/:lat/:lng',
          name: AppRoute.PLACE_LOCATION,
          component: Place,
        },
        {
          path: '/place/coords/:lat/:lng',
          name: AppRoute.PLACE_COORDS,
          component: Place,
        },
        {
          path: '/location',
          name: AppRoute.MY_LOCATION,
          component: () => import('@/views/location/MyLocation.vue'),
        },
        {
          path: '/transit/route/:feedId/:routeId',
          name: AppRoute.TRANSIT_ROUTE,
          component: () => import('@/views/transit/TransitRouteDetail.vue'),
          props: true,
        },
        {
          path: '/note/create',
          name: AppRoute.NOTE_CREATE,
          component: () => import('@/views/notes/CreateNote.vue'),
        },
        {
          path: '/edit/new',
          name: AppRoute.QUICK_EDIT_NEW,
          component: () => import('@/views/quick-edit/QuickEditNew.vue'),
        },
        {
          path: '/edit/:type(node|way|relation)/:id(\\d+)',
          name: AppRoute.QUICK_EDIT_ELEMENT,
          component: () => import('@/views/quick-edit/QuickEditElement.vue'),
          props: true,
        },
        {
          path: '/note/:id',
          name: AppRoute.NOTE,
          component: () => import('@/views/notes/NoteDetail.vue'),
          props: true,
        },
        {
          path: '/library',
          name: AppRoute.LIBRARY,
          component: Library,
          redirect: { name: AppRoute.LIBRARY_COLLECTIONS },
          meta: {
            auth: true,
          },
          children: [
            {
              path: 'collections',
              name: AppRoute.LIBRARY_COLLECTIONS,
              component: Collections,
            },
            {
              path: 'routes',
              name: AppRoute.LIBRARY_ROUTES,
              component: () => import('@/views/library/routes/Routes.vue'),
            },
            {
              path: 'layers',
              name: AppRoute.LIBRARY_LAYERS,
              component: Layers,
            },
            {
              path: 'canvases',
              name: AppRoute.LIBRARY_CANVASES,
              component: () => import('@/views/library/canvases/Canvases.vue'),
            },
          ],
        },
        {
          path: '/library/archive/:kind(collections|routes|layers|canvases)',
          name: AppRoute.LIBRARY_ARCHIVE,
          component: () => import('@/views/library/Archive.vue'),
          props: true,
          meta: {
            auth: true,
          },
        },
        {
          path: '/library/collections/:id',
          name: AppRoute.COLLECTION,
          component: Collection,
          props: true,
        },
        {
          path: '/layers/new',
          name: AppRoute.LAYER_EDITOR_NEW,
          component: () => import('@/views/library/layers/LayerEditor.vue'),
        },
        {
          path: '/layers/:id/edit',
          name: AppRoute.LAYER_EDITOR,
          component: () => import('@/views/library/layers/LayerEditor.vue'),
          props: true,
        },
        {
          path: '/canvases/:id',
          name: AppRoute.CANVAS_EDITOR,
          component: () => import('@/views/library/canvases/CanvasEditor.vue'),
          props: true,
          meta: {
            auth: true,
            // A canvas is a workspace, not a passing detail view: on mobile
            // the sheet stays put until it is closed deliberately.
            // The middle detent sits low: on a canvas the map is the work,
            // so the half-open panel shows a few rows without burying it.
            // The first entry is a fallback — the peek measures the header.
            sheet: { dismissable: false, snapPoints: ['160px', 0.4, 1] },
          },
        },
        {
          path: '/c/:token',
          name: AppRoute.CANVAS_PUBLIC,
          component: () => import('@/views/library/canvases/PublicCanvas.vue'),
          props: true,
          meta: {
            // A public link has to open for someone who isn't signed in —
            // overrides the map subtree's own `auth: true`.
            auth: false,
          },
        },
        {
          path: '/shared/:token',
          name: AppRoute.COLLECTION_PUBLIC,
          component: () => import('@/views/library/collections/PublicCollection.vue'),
          props: true,
          meta: { auth: false },
        },
        {
          path: '/routes/new',
          name: AppRoute.ROUTE_BUILDER,
          component: () => import('@/views/routes/RouteBuilder.vue'),
        },
        {
          path: '/routes/:id/edit',
          name: AppRoute.ROUTE_BUILDER_EDIT,
          component: () => import('@/views/routes/RouteBuilder.vue'),
          props: true,
        },
        {
          path: '/routes/:id',
          name: AppRoute.ROUTE_DETAIL,
          component: () => import('@/views/routes/RouteDetail.vue'),
          props: true,
        },
        {
          path: '/lookout',
          name: AppRoute.LOOKOUT,
          component: Lookout,
          meta: {
            auth: true,
          },
        },
        {
          path: '/lookout/friend/:handle',
          name: AppRoute.FRIEND_DETAIL,
          component: () => import('@/views/friends/FriendDetail.vue'),
          props: true,
          meta: {
            auth: true,
          },
        },
        {
          path: '/lookout/tracker/:id',
          name: AppRoute.TRACKER_DETAIL,
          component: () => import('@/views/trackers/TrackerDetail.vue'),
          props: true,
          meta: {
            auth: true,
          },
        },
        // Redirects from old paths
        {
          path: '/friends',
          redirect: '/lookout',
        },
        {
          path: '/friends/:handle',
          redirect: to => ({
            name: AppRoute.FRIEND_DETAIL,
            params: { handle: to.params.handle },
          }),
        },
        {
          path: '/trackers',
          redirect: '/lookout',
        },
        {
          path: '/trackers/:id',
          redirect: to => ({
            name: AppRoute.TRACKER_DETAIL,
            params: { id: to.params.id },
          }),
        },
        {
          path: '/timeline',
          name: AppRoute.TIMELINE,
          component: () => import('@/views/timeline/Timeline.vue'),
          meta: {
            auth: true,
          },
        },
        {
          path: '/offline-maps',
          name: AppRoute.OFFLINE_MAPS,
          component: () => import('@/views/offline/OfflineMaps.vue'),
        },
        {
          path: '/offline-maps/new',
          name: AppRoute.OFFLINE_MAPS_NEW,
          component: () => import('@/views/offline/NewOfflineMap.vue'),
          meta: { sheet: OFFLINE_AREA_SHEET },
        },
        {
          path: '/offline-maps/:id/edit',
          name: AppRoute.OFFLINE_MAPS_EDIT,
          component: () => import('@/views/offline/NewOfflineMap.vue'),
          meta: { sheet: OFFLINE_AREA_SHEET },
          props: true,
        },
        {
          path: '/map-styles/new',
          name: AppRoute.MAP_STYLE_NEW,
          component: () => import('@/views/map-styles/MapStyleEditor.vue'),
          meta: { auth: true },
        },
        {
          path: '/map-styles/:id/edit',
          name: AppRoute.MAP_STYLE_EDITOR,
          component: () => import('@/views/map-styles/MapStyleEditor.vue'),
          props: true,
          meta: { auth: true },
        },
      ],
    },
    {
      path: '/settings',
      name: AppRoute.SETTINGS,
      components: {
        default: Map,
        dialogContent: Settings,
      },
      meta: {
        auth: true,
        dialog: true,
      },
      beforeEnter: [keepDefaultView],
      children: [
        {
          path: '/settings/account',
          name: AppRoute.ACCOUNT,
          component: Account,
        },
        {
          path: '/settings/behavior',
          name: AppRoute.BEHAVIOR,
          component: Behavior,
        },
        {
          path: '/settings/appearance',
          name: AppRoute.APPEARANCE,
          component: Appearance,
        },
        {
          path: '/settings/map',
          redirect: '/settings/appearance',
        },
        {
          path: '/settings/navigation',
          name: AppRoute.NAVIGATION_SETTINGS,
          component: () => import('@/views/settings/pages/NavigationPage.vue'),
        },
        {
          path: '/settings/ask',
          name: AppRoute.ASK_SETTINGS,
          component: () => import('@/views/settings/pages/AskPage.vue'),
        },
        {
          path: '/settings/vehicles',
          redirect: { path: '/settings/navigation', hash: '#vehicles' },
        },
        {
          path: '/settings/users',
          name: AppRoute.USERS,
          component: Users,
        },
        {
          path: '/settings/users/:id',
          name: AppRoute.USER_DETAIL,
          component: () => import('@/views/settings/pages/UserDetail.vue'),
        },
        {
          path: '/settings/roles',
          name: AppRoute.ROLES,
          component: () => import('@/views/settings/pages/RolesPage.vue'),
        },
        {
          path: '/settings/roles/:id',
          name: AppRoute.ROLE_DETAIL,
          component: () => import('@/views/settings/pages/RoleDetail.vue'),
        },
        {
          path: '/settings/permissions',
          name: AppRoute.PERMISSIONS_PAGE,
          component: () => import('@/views/settings/pages/PermissionsPage.vue'),
        },
        {
          path: '/settings/permissions/:id',
          name: AppRoute.PERMISSION_DETAIL,
          component: () => import('@/views/settings/pages/PermissionDetail.vue'),
        },
        {
          path: '/settings/integrations',
          name: AppRoute.INTEGRATIONS,
          component: Integrations,
        },
        {
          path: '/settings/system-integrations',
          name: AppRoute.SYSTEM_INTEGRATIONS,
          component: () => import('@/views/settings/pages/SystemIntegrations.vue'),
        },
        ...DEV_ROUTES,
      ],
    },
    {
      path: '/street/:id',
      name: AppRoute.STREET,
      component: Map,
      meta: {
        auth: true,
        hideUI: true,
      },
      beforeEnter: async (to, from) => {
        const id = to.params.id
        if (!id) {
          return { name: AppRoute.MAP }
        }
      },
    },
    {
      path: '/:pathMatch(.*)*',
      name: AppRoute.NOT_FOUND,
      component: NotFound,
    },
  ],
})

router.beforeEach(async (to, from) => {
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

export default router
