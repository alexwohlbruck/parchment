import { beforeEach, describe, expect, mock, test } from 'bun:test'
import { createDbMock } from '../../test/db-mock'

const dbMock = createDbMock()
mock.module('../../db', () => ({ db: dbMock.db }))

const { createMapStyle, generateMapStyle, MapStyleGenerationError, MapStyleLimitError, MAX_MAP_STYLES } = await import(
  './map-style.service'
)

beforeEach(() => dbMock.reset())
import { MAP_STYLE_COLOR_GROUPS, type MapStyleColors } from '../../types/map-style.types'
import type { ChatRequest, LanguageModelCapability } from '../../types/language-model.types'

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

describe('createMapStyle', () => {
  const row = { id: 's1', userId: 'u1', name: 'Mine', palette, createdAt: new Date(0), updatedAt: new Date(0) }

  test('saves a style for its owner', async () => {
    dbMock.queueSelect([{ total: MAX_MAP_STYLES - 1 }])
    dbMock.setReturningRows([row])

    const style = await createMapStyle('u1', { name: 'Mine', palette })

    expect(dbMock.inserted[0]).toMatchObject({ userId: 'u1', name: 'Mine' })
    expect(style).toMatchObject({ id: 's1', createdAt: '1970-01-01T00:00:00.000Z' })
  })

  test('refuses another once the user has the maximum', async () => {
    dbMock.queueSelect([{ total: MAX_MAP_STYLES }])

    await expect(createMapStyle('u1', { name: 'Mine', palette })).rejects.toBeInstanceOf(MapStyleLimitError)
    expect(dbMock.insertCount).toBe(0)
  })
})
