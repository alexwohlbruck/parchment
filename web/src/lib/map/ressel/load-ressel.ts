import { ref } from 'vue'
import { api } from '@/lib/api'
import { keptPath } from '@/lib/map/ressel/kept-module'
import type { ResselModule } from '@/types/ressel.types'

/** Set in development builds only: a module served beside the app. */
const localAddress: string | undefined = import.meta.env.VITE_RESSEL_MODULE_URL?.trim()

/** The build kept on this device, for a start without a network. */
const KEPT_BUILD_KEY = 'parchment-ressel-build'

export function keptBuild() {
  const build = localStorage.getItem(KEPT_BUILD_KEY)
  return build && /^[\w-]+(?:\.[\w-]+)*$/.test(build) ? build : null
}

export function setKeptBuild(build: string | null) {
  if (build) localStorage.setItem(KEPT_BUILD_KEY, build)
  else localStorage.removeItem(KEPT_BUILD_KEY)
}

export interface ServedModule {
  path: string
  /** Absent on a server from before devices could keep the module. */
  files?: { name: string; bytes: number }[]
}

/** False once the server has said that it has no module. */
export const resselOffered = ref(true)

let pending: Promise<ServedModule | undefined> | undefined

/** Share a concurrent startup probe, but allow later checks for a newer build. */
export function askForRessel(): Promise<ServedModule | undefined> {
  return pending ??= lookup().finally(() => { pending = undefined })
}

async function lookup(retry = true): Promise<ServedModule | undefined> {
  if (localAddress) return { path: localAddress }
  try {
    const { data } = await api.get<ServedModule>('/engines/ressel', { silent: true })
    // A user-selected API must not be able to import code from a different origin.
    if (!/^\/engines\/ressel\/[\w-]+(?:\.[\w-]+)*\/[\w-]+(?:\.[\w-]+)*\/ressel\.mjs$/.test(data.path)) return undefined
    resselOffered.value = true
    return data
  } catch (error) {
    const response = (error as { response?: { status: number } }).response
    if (response?.status === 403 || response?.status === 404) {
      resselOffered.value = false
      return undefined
    }
    if (response && response.status < 500) return undefined
    const build = !response && keptBuild()
    if (build) return { path: keptPath(build, 'ressel.mjs') }
    if (retry && navigator.onLine) return lookup(false)
    return undefined
  }
}

let attempt = 0

// A browser can remember a failed import for the lifetime of the page.
export async function loadRessel(
  importModule: (url: string) => Promise<ResselModule> = url => import(/* @vite-ignore */ url),
): Promise<ResselModule> {
  const address = (await askForRessel())?.path
  if (!address) throw new Error('No Ressel module')
  const url = new URL(address, location.origin)
  if (attempt && !localAddress) url.searchParams.set('retry', String(attempt))
  attempt++
  try {
    return await importModule(url.href)
  } catch (error) {
    if (localAddress || !navigator.onLine || address.startsWith('/engines/ressel/kept/')) throw error
    const next = (await askForRessel())?.path
    if (!next) throw error
    const retry = new URL(next, location.origin)
    retry.searchParams.set('retry', String(attempt++))
    return importModule(retry.href)
  }
}
