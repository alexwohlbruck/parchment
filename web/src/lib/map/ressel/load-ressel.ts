import type { ResselModule } from '@/types/ressel.types'

const address: string | undefined = import.meta.env.VITE_RESSEL_MODULE_URL?.trim()

/** Whether this build was told where the engine's module is; without an address the engine is never offered. */
export const hasRessel = !!address

/** Imports the engine from its own address, so it is in no bundle. */
export async function loadRessel(): Promise<ResselModule> {
  if (!address) throw new Error('No Ressel module address')
  return import(/* @vite-ignore */ new URL(address, location.href).href)
}
