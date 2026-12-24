import { ref } from 'vue'
import { api } from '@/lib/api'
import type { ResselModule } from '@/types/ressel.types'

/** Set in development builds only: a module served beside the app. */
const localAddress: string | undefined = import.meta.env.VITE_RESSEL_MODULE_URL?.trim()

/** False once the server has said that it has no module for this account. */
export const resselOffered = ref(true)

/**
 * Asks the server where the engine's module is. Call it only for an account
 * that may use the engine; the server refuses everybody else.
 */
export async function findRessel(): Promise<string | undefined> {
  if (localAddress) return localAddress
  try {
    const { data } = await api.get<{ path: string }>('/engines/ressel', { silent: true })
    resselOffered.value = true
    return data.path
  } catch (error) {
    const status = (error as { response?: { status: number } }).response?.status
    if (status === 403 || status === 404) resselOffered.value = false
    return undefined
  }
}

/** Imports the engine from its own address, so it is in no bundle. */
export async function loadRessel(): Promise<ResselModule> {
  const address = await findRessel()
  if (!address) throw new Error('No Ressel module for this account')
  return import(/* @vite-ignore */ new URL(address, location.origin).href)
}
