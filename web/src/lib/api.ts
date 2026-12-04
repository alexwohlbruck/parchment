import axios, { AxiosError } from 'axios'
import { toast } from '@/lib/toast'
import { useStorage } from '@vueuse/core'
import { isTauri } from '@/lib/platform/tauri'
import { watchEffect } from 'vue'
import { DEFAULT_SERVER_URL, APP_NAME_SHORT } from '@/lib/app-info'
import { storedLocale, translate } from '@/lib/i18n'
import {
  configureConnectivityProbe,
  isOffline,
  reportServerReachable,
  reportServerUnreachable,
} from '@/lib/connectivity'
import {
  NetworkErrorKind,
  OfflineRequestError,
  classifyNetworkError,
  tagNetworkError,
} from '@/lib/network-errors'
import {
  INTEGRATION_FAILURE_STATUSES,
  clearIntegrationDegraded,
  markIntegrationDegraded,
} from '@/lib/integrations/integration-health'

// Reactive server URL from localStorage, defaults to api.parchment.app
const serverUrl = useStorage('parchment-selected-server', DEFAULT_SERVER_URL)

// Which build-time default the stored selection came from. `useStorage` only
// consults the default when the key is absent, so a deployment that later
// declares a different API origin (a branch preview moving to its own host, a
// self-hosted instance changing address) would be ignored forever in favour of
// a stale value — the app keeps calling a server that isn't there, and sign-in
// appears not to persist because the session cookie belongs to another origin.
//
// Adopt a changed default only when the user was still on the previous one:
// an explicitly chosen server (via the sign-in screen's server picker) is a
// deliberate choice and must survive.
const defaultServerUrl = useStorage(
  'parchment-default-server',
  DEFAULT_SERVER_URL,
)
if (defaultServerUrl.value !== DEFAULT_SERVER_URL) {
  if (serverUrl.value === defaultServerUrl.value) {
    serverUrl.value = DEFAULT_SERVER_URL
  }
  defaultServerUrl.value = DEFAULT_SERVER_URL
}

/** Request timeout (ms). Prevents "loads forever" when the server doesn't respond. */
const REQUEST_TIMEOUT_MS = 15000

export const api = axios.create({
  withCredentials: !isTauri, // Only use credentials for web
  baseURL: serverUrl.value,
  timeout: REQUEST_TIMEOUT_MS,
})

watchEffect(() => {
  api.defaults.baseURL = serverUrl.value
})

/** The session `api` carries, for a plain `fetch` to our server. */
export function apiFetchAuth(): { credentials: RequestCredentials; headers: Record<string, string> } {
  const authorization = api.defaults.headers.common['Authorization']
  return {
    credentials: api.defaults.withCredentials ? 'include' : 'omit',
    headers: typeof authorization === 'string' ? { Authorization: authorization } : {},
  }
}

// Send locale to backend for localized responses (e.g. weather, directions, place names)
api.interceptors.request.use(config => {
  config.headers.set('Accept-Language', storedLocale.value)
  return config
})

// While offline, don't attempt reads at all — fail them instantly with a
// typed, quiet error so callers fall back to cached data instead of each
// burning a 15s timeout. Writes pass through: they're either queued by the
// sync layer before reaching axios or allowed to fail loudly. Opt out with
// `allowOffline: true` (e.g. connectivity probes).
api.interceptors.request.use(config => {
  const isRead = (config.method ?? 'get').toLowerCase() === 'get'
  if (isRead && isOffline.value && !config.allowOffline) {
    return Promise.reject(new OfflineRequestError(config))
  }
  return config
})

// The probe used to recover from "server unreachable": any HTTP response,
// including an error status, proves the wire works again.
configureConnectivityProbe(async () => {
  try {
    await api.get('/', { allowOffline: true, silent: true, timeout: 5000 })
    return true
  } catch (error) {
    return axios.isAxiosError(error) && error.response !== undefined
  }
})

export function setServerUrl(url: string): void {
  serverUrl.value = url
}

/**
 * Get the reactive server URL ref
 */
export function useServerUrl() {
  return serverUrl
}

let onUnauthorized: (() => void) | undefined

/** Called on every 401 response. The app registers its sign-in redirect here. */
export function setUnauthorizedHandler(handler: () => void): void {
  onUnauthorized = handler
}

function getErrorMessage(
  error: AxiosError,
  kind: NetworkErrorKind,
): {
  title: string
  description?: string
} {
  const { response } = error
  const data = response?.data as any

  if (kind === NetworkErrorKind.Timeout) {
    return {
      title: translate('messages.error.timeout.title'),
      description: translate('messages.error.timeout.description'),
    }
  }

  if (kind === NetworkErrorKind.Unreachable) {
    return {
      title: translate('messages.error.network.title'),
      description: translate(
        'messages.error.network.description',
        {
          appName: APP_NAME_SHORT,
        },
      ),
    }
  }

  if (data?.errors) {
    return {
      title: translate('messages.unknownError'),
      description: `${data.message} on ${data.on}: ${data.property}`,
    }
  }

  if (data?.message) {
    return {
      title: data.message,
    }
  }

  if (response?.status || response?.statusText) {
    return {
      title: response.statusText || response.status.toString(),
    }
  }

  if (error.message) {
    return {
      title: error.message,
    }
  }

  return {
    title: translate('messages.unknownError'),
  }
}

api.interceptors.response.use(
  response => {
    reportServerReachable()
    if (response.config.integrationId) {
      clearIntegrationDegraded(response.config.integrationId)
    }
    return response
  },
  error => {
    const kind = classifyNetworkError(error)
    tagNetworkError(error, kind)

    // A response — any response — proves the server is reachable; the
    // opposite means it isn't and the connectivity layer should start
    // probing for its return.
    if (error?.response) {
      reportServerReachable()
    } else if (
      kind === NetworkErrorKind.Unreachable ||
      kind === NetworkErrorKind.Timeout
    ) {
      reportServerUnreachable()
    }

    // Being offline is a state, not an error — the connectivity layer and
    // offline UI own communicating it. Cancels are intentional.
    if (
      kind === NetworkErrorKind.Offline ||
      kind === NetworkErrorKind.Cancelled
    ) {
      return Promise.reject(error)
    }

    const status = error.response?.status as number | undefined

    // Session probe — any failure is handled silently by the caller.
    if (error.request?.responseURL?.includes('/auth/sessions/current')) {
      return Promise.reject(error)
    }

    // A broken third-party integration isn't the user's fault mid-task:
    // flag it for repair in settings instead of toasting.
    const integrationId = error.config?.integrationId as string | undefined
    if (
      integrationId &&
      status !== undefined &&
      INTEGRATION_FAILURE_STATUSES.includes(status)
    ) {
      markIntegrationDegraded(
        integrationId,
        (error.response?.data as { message?: string } | undefined)?.message,
      )
      return Promise.reject(error)
    }

    const { title, description } = getErrorMessage(error, kind)

    if (status === 401) onUnauthorized?.()

    // Callers can suppress error toasts entirely via `silent: true`
    // on the request config, or opt individual statuses out via
    // `silentStatuses: [425, ...]` — useful for polling loops where an
    // "expected" 4xx would otherwise spam the user with errors.
    const cfg = error.config as
      | { silent?: boolean; silentStatuses?: number[] }
      | undefined
    if (
      cfg?.silent ||
      (status !== undefined && cfg?.silentStatuses?.includes(status))
    ) {
      return Promise.reject(error)
    }

    // Unreachable/timeout failures tend to arrive in bursts (every feature
    // that had a request in flight). Share one toast id so they collapse
    // into a single message instead of stacking.
    const connectionProblem =
      kind === NetworkErrorKind.Unreachable || kind === NetworkErrorKind.Timeout
    toast.error(title, {
      description,
      cause: error,
      ...(connectionProblem ? { id: 'network-error' } : {}),
    })

    return Promise.reject(error)
  },
)
