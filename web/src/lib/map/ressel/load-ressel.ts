import { ref } from 'vue'
import { api } from '@/lib/api'
import { keptPath } from '@/lib/map/ressel/kept-module'
import type { ResselModule } from '@/types/ressel.types'

/** Set in development builds only: a module served beside the app. */
const localAddress: string | undefined = import.meta.env.VITE_RESSEL_MODULE_URL?.trim()

/** The build kept on this device, for a start without a network. */
const KEPT_BUILD_KEY = 'parchment-ressel-build'

export const keptBuild = () => localStorage.getItem(KEPT_BUILD_KEY)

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

async function lookup(): Promise<ServedModule | undefined> {
  if (localAddress) return { path: localAddress }
  try {
    const { data } = await api.get<ServedModule>('/engines/ressel', { silent: true })
    // A user-selected API must not be able to import code from a different origin.
    if (!/^\/engines\/ressel\/[\w-]+(?:\.[\w-]+)*\/[\w-]+(?:\.[\w-]+)*\/ressel\.mjs$/.test(data.path)) return undefined
    resselOffered.value = true
    return data
  } catch (error) {
    const response = (error as { response?: { status: number } }).response
    if (response?.status === 403 || response?.status === 404) resselOffered.value = false
    const build = !response && keptBuild()
    return build ? { path: keptPath(build, 'ressel.mjs') } : undefined
  }
}

/** Imports the engine from its own address, so it is in no bundle. */
export async function loadRessel(): Promise<ResselModule> {
  const address = (await askForRessel())?.path
  if (!address) throw new Error('No Ressel module')
  return import(/* @vite-ignore */ new URL(address, location.origin).href)
}
