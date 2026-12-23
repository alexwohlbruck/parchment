import type { ResselModule } from '@/types/ressel.types'

const address: string | undefined = import.meta.env.VITE_RESSEL_MODULE_URL?.trim()

/** Whether this build was told where the engine's module is; without an address the engine is never offered. */
export const hasRessel = !!address

/** Imports the engine from its own address, so it is in no bundle. `stand-in` names the fake one, in development only. */
export function loadRessel(): Promise<ResselModule> {
  if (!address) return Promise.reject(new Error('No Ressel module address'))
  if (import.meta.env.DEV && address === 'stand-in') return import('@/dev/ressel/stand-in')
  return import(/* @vite-ignore */ address)
}
