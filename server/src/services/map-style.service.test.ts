import { describe, expect, test } from 'bun:test'
import { generateMapStyle, MapStyleGenerationError } from './map-style.service'
import { MAP_STYLE_COLOR_GROUPS, type MapStyleColors } from '../types/map-style.types'
import type { ChatRequest, LanguageModelCapability } from '../types/language-model.types'

const colors = (hex: string) =>
  Object.fromEntries(
    Object.entries(MAP_STYLE_COLOR_GROUPS).map(([group, keys]) => [group, Object.fromEntries(keys.map(k => [k, hex]))]),
  ) as MapStyleColors

const palette = { light: colors('#efe6d2'), dark: colors('#202a36'), font: 'EB Garamond' as const, uppercaseRoadLabels: true }

const flat = (c: MapStyleColors) =>
  Object.fromEntries(Object.entries(c).flatMap(([group, keys]) => Object.entries(keys).map(([k, v]) => [`${group}_${k}`, v])))

const toolArgs = (name: string, p = palette) => ({ name, font: p.font, uppercaseRoadLabels: p.uppercaseRoadLabels, light: flat(p.light), dark: flat(p.dark) })

function modelReturning(args: unknown): LanguageModelCapability & { requests: ChatRequest[] } {
  const requests: ChatRequest[] = []
  return {
    requests,
    async complete(request) {
      requests.push(request)
      return {
        message: {
          role: 'assistant',
          content: null,
          tool_calls: [{ id: '1', type: 'function', function: { name: 'set_map_style', arguments: JSON.stringify(args) } }],
        },
      }
    },
  }
}

describe('generateMapStyle', () => {
  test('returns the name and palette the model chose', async () => {
    const model = modelReturning(toolArgs('Old atlas'))
    expect(await generateMapStyle(model, 'a faded 19th century atlas')).toEqual({ name: 'Old atlas', palette })
    expect(model.requests[0].toolChoice).toBe('required')
    expect(model.requests[0].messages.at(-1)).toEqual({ role: 'user', content: 'a faded 19th century atlas' })
  })

  test('names the style after the description when the model leaves it blank', async () => {
    const model = modelReturning(toolArgs(' '))
    expect((await generateMapStyle(model, 'Tokyo at night')).name).toBe('Tokyo at night')
  })

  test('fails on an incomplete palette', async () => {
    const model = modelReturning({ ...toolArgs('Half'), dark: undefined })
    await expect(generateMapStyle(model, 'half a style')).rejects.toBeInstanceOf(MapStyleGenerationError)
  })

  test('reads a variant the model sent as a JSON string', async () => {
    const args = toolArgs('Strung')
    const model = modelReturning({ ...args, dark: JSON.stringify(args.dark) })
    expect((await generateMapStyle(model, 'strung')).palette).toEqual(palette)
  })

  test('fails when the model answers in prose', async () => {
    const model: LanguageModelCapability = {
      complete: async () => ({ message: { role: 'assistant', content: 'Here is a lovely palette!' } }),
    }
    await expect(generateMapStyle(model, 'anything')).rejects.toBeInstanceOf(MapStyleGenerationError)
  })
})
