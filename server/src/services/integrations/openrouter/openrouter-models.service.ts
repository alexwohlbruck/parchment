import type { LanguageModelOption } from '../../../types/language-model.types'
import { toModelOptions } from '../../../lib/integrations/openrouter-models'
import { OPENROUTER_API } from './openrouter-integration'

const CACHE_MS = 24 * 60 * 60 * 1000

let cached: { at: number; models: LanguageModelOption[] } | null = null

/** OpenRouter's catalogue is public, so this needs no key and is shared by everyone. */
export async function listOpenRouterModels(): Promise<LanguageModelOption[]> {
  if (cached && Date.now() - cached.at < CACHE_MS) return cached.models
  const response = await fetch(`${OPENROUTER_API}/models?supported_parameters=tools`, {
    signal: AbortSignal.timeout(10_000),
  })
  if (!response.ok) throw new Error(`OpenRouter responded ${response.status}`)
  const body: any = await response.json()
  cached = { at: Date.now(), models: toModelOptions(body?.data ?? []) }
  return cached.models
}
