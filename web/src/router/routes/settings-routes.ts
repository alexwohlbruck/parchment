import type { RouteRecordRaw } from 'vue-router'

import Map from '@/views/Map.vue'

import { AppRoute } from '@/router/app-route'
import { useAskService } from '@/services/ask/ask.service'
import { isAskConfigured } from '@/lib/ask/ask-access'

// Dev-only. `import.meta.env.DEV` is statically replaced, so production builds
// drop this route and everything it reaches (`@/dev/gpx-simulator`, the
// impersonation controls). See `@/dev/gpx-simulator/index.ts`.
const DEV_ROUTES: RouteRecordRaw[] = import.meta.env.DEV
  ? [
      {
        path: '/settings/developer',
        name: AppRoute.DEVELOPER,
        component: () => import('@/views/settings/pages/DeveloperPage.vue'),
      },
    ]
  : []

async function requireAskConfigured() {
  const access = await useAskService().loadAccess().catch(() => null)
  return isAskConfigured(access) || { name: AppRoute.SETTINGS }
}

function keepDefaultView(to, from) {
  if (from.matched.length) {
    to.matched[0].components.default = from.matched[0].components.default
  }
}

export const settingsRoute: RouteRecordRaw = {
  path: '/settings',
  name: AppRoute.SETTINGS,
  components: {
    default: Map,
    dialogContent: () => import('@/views/settings/Settings.vue'),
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
      component: () => import('@/views/settings/pages/AccountPage.vue'),
    },
    {
      path: '/settings/behavior',
      name: AppRoute.BEHAVIOR,
      component: () => import('@/views/settings/pages/BehaviorPage.vue'),
    },
    {
      path: '/settings/appearance',
      name: AppRoute.APPEARANCE,
      component: () => import('@/views/settings/pages/AppearancePage.vue'),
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
      beforeEnter: requireAskConfigured,
    },
    {
      path: '/settings/connections',
      name: AppRoute.CONNECTIONS,
      component: () => import('@/views/settings/pages/ConnectionsPage.vue'),
    },
    {
      path: '/settings/vehicles',
      redirect: { path: '/settings/navigation', hash: '#vehicles' },
    },
    {
      path: '/settings/users',
      name: AppRoute.USERS,
      component: () => import('@/views/settings/pages/UsersPage.vue'),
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
      component: () => import('@/views/settings/pages/IntegrationsPage.vue'),
    },
    {
      path: '/settings/system-integrations',
      name: AppRoute.SYSTEM_INTEGRATIONS,
      component: () => import('@/views/settings/pages/SystemIntegrationsPage.vue'),
    },
    ...DEV_ROUTES,
  ],
}
