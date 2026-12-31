import { api } from '@/lib/api'
import { readFlagCredits, type FlagCredit } from '@/lib/about/flag-credits'

/** The credits for the map's flag pictures. Empty offline and on a server without them. */
export async function fetchFlagCredits(): Promise<FlagCredit[]> {
  try {
    const response = await fetch(`${api.defaults.baseURL}/proxy/barrelman/objects/flags/credits`)
    return response.ok ? readFlagCredits(await response.json()) : []
  } catch {
    return []
  }
}
