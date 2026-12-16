import type { LanguageModelOption } from '../../types/language-model.types'

interface OpenRouterModel {
  id: string
  name: string
  created?: number
  expiration_date?: string | null
  supported_parameters?: string[]
  pricing?: { prompt?: string; completion?: string }
}

const perMillion = (price?: string) => Math.round(Number(price ?? 0) * 1e8) / 100

/** Models that can call tools, without `:free`/`:batch` variants or retired ones, newest first. */
export function toModelOptions(models: OpenRouterModel[], now = new Date()): LanguageModelOption[] {
  return models
    .filter(
      (model) =>
        !model.id.includes(':') &&
        model.supported_parameters?.includes('tools') &&
        !(model.expiration_date && new Date(model.expiration_date) <= now),
    )
    .sort((a, b) => (b.created ?? 0) - (a.created ?? 0))
    .map((model) => {
      const [provider, name] = model.name.includes(': ')
        ? model.name.split(/: (.*)/s)
        : [undefined, model.name]
      return {
        id: model.id,
        name: name!,
        ...(provider ? { provider } : {}),
        inputPrice: perMillion(model.pricing?.prompt),
        outputPrice: perMillion(model.pricing?.completion),
      }
    })
}
