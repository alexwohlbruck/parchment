import type { RouteRecordRaw } from 'vue-router'

import Map from '@/views/Map.vue'
// Recovery must be available even when every lazy chunk from the previous release is gone.
import ViewUnavailable from '@/views/ViewUnavailable.vue'
import type { SheetMeta } from '@/types/app.types'

import { AppRoute } from '@/router/app-route'

// Opening the sheet past half shouldn't shrink the square that frames the area.
const OFFLINE_AREA_SHEET: SheetMeta = { maxObstructingSnapIndex: 1 }

export const mapRoute: RouteRecordRaw = {
  path: '/',
  name: AppRoute.MAP,
  component: Map,
  meta: {
    transition: 'slide',
    // Gates the whole map subtree: children inherit it through the merged `to.meta`.
    auth: true,
  },
  children: [
    {
      path: '/offline',
      name: AppRoute.OFFLINE,
      component: ViewUnavailable,
    },
    {
      path: '/dashboard',
      name: AppRoute.DASHBOARD,
      component: () => import('@/views/dashboard/Dashboard.vue'),
      meta: {
        auth: true,
      },
    },
    {
      path: '/directions',
      name: AppRoute.DIRECTIONS,
      component: () => import('@/views/directions/Directions.vue'),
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
      component: () => import('@/views/directions/TripDetail.vue'),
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
      component: () => import('@/views/place/Place.vue'),
    },
    {
      path: '/place/provider/:provider/:placeId',
      name: AppRoute.PLACE_PROVIDER,
      component: () => import('@/views/place/Place.vue'),
    },
    {
      path: '/place/location/:name/:lat/:lng',
      name: AppRoute.PLACE_LOCATION,
      component: () => import('@/views/place/Place.vue'),
    },
    {
      path: '/place/coords/:lat/:lng',
      name: AppRoute.PLACE_COORDS,
      component: () => import('@/views/place/Place.vue'),
    },
    {
      path: '/location',
      name: AppRoute.MY_LOCATION,
      component: () => import('@/views/my-location/MyLocation.vue'),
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
      component: () => import('@/views/library/Library.vue'),
      redirect: { name: AppRoute.LIBRARY_COLLECTIONS },
      meta: {
        auth: true,
      },
      children: [
        {
          path: 'collections',
          name: AppRoute.LIBRARY_COLLECTIONS,
          component: () => import('@/views/library/collections/Collections.vue'),
        },
        {
          path: 'routes',
          name: AppRoute.LIBRARY_ROUTES,
          component: () => import('@/views/library/routes/Routes.vue'),
        },
        {
          path: 'layers',
          name: AppRoute.LIBRARY_LAYERS,
          component: () => import('@/views/library/layers/Layers.vue'),
        },
        {
          path: 'canvases',
          name: AppRoute.LIBRARY_CANVASES,
          component: () => import('@/views/library/canvas/Canvases.vue'),
        },
        {
          path: 'trips',
          name: AppRoute.LIBRARY_TRIPS,
          component: () => import('@/views/library/trips/Trips.vue'),
        },
      ],
    },
    {
      path: '/library/archive/:kind(collections|routes|layers|canvases|trips)',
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
      component: () => import('@/views/library/collections/Collection.vue'),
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
      component: () => import('@/views/library/canvas/CanvasEditor.vue'),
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
      component: () => import('@/views/library/canvas/PublicCanvas.vue'),
      props: true,
      meta: {
        // A public link has to open for someone who isn't signed in —
        // overrides the map subtree's own `auth: true`.
        auth: false,
      },
    },
    {
      path: '/r/:token',
      name: AppRoute.ROUTE_PUBLIC,
      component: () => import('@/views/library/routes/PublicRoute.vue'),
      props: true,
      meta: { auth: false },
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
      component: () => import('@/views/library/routes/RouteBuilder.vue'),
    },
    {
      path: '/routes/:id/edit',
      name: AppRoute.ROUTE_BUILDER_EDIT,
      component: () => import('@/views/library/routes/RouteBuilder.vue'),
      props: true,
    },
    {
      path: '/routes/:id',
      name: AppRoute.ROUTE_DETAIL,
      component: () => import('@/views/library/routes/RouteDetail.vue'),
      props: true,
    },
    {
      path: '/lookout',
      name: AppRoute.LOOKOUT,
      component: () => import('@/views/lookout/Lookout.vue'),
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
      path: '/lookout/device/:id',
      name: AppRoute.DEVICE_DETAIL,
      component: () => import('@/views/devices/DeviceDetail.vue'),
      props: true,
      meta: {
        auth: true,
      },
    },
    {
      path: '/lookout/tracker/:id',
      name: AppRoute.TRACKER_DETAIL,
      component: () => import('@/views/vehicles/VehicleDetail.vue'),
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
  ],
}
