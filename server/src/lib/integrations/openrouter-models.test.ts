import { describe, expect, test } from 'bun:test'
import { toModelOptions } from './openrouter-models'

const model = (id: string, extra: Record<string, unknown> = {}) => ({
  id,
  name: `Meta: ${id}`,
  created: 1,
  supported_parameters: ['tools'],
  pricing: { prompt: '0.00000007', completion: '0.00000035' },
  ...extra,
})

describe('toModelOptions', () => {
  test('splits the provider from the name and prices per million tokens', () => {
    expect(toModelOptions([model('meta/muse-ember-1.1')])).toEqual([
      { id: 'meta/muse-ember-1.1', name: 'meta/muse-ember-1.1', provider: 'Meta', inputPrice: 0.07, outputPrice: 0.35 },
    ])
  })

  test('keeps only current models that can call tools, newest first', () => {
    const options = toModelOptions(
      [
        model('old'),
        model('new', { created: 2 }),
        model('no-tools', { supported_parameters: ['temperature'] }),
        model('new:free'),
        model('retired', { expiration_date: '2026-01-01' }),
      ],
      new Date('2026-12-16'),
    )
    expect(options.map((option) => option.id)).toEqual(['new', 'old'])
  })

  test('leaves a name without a provider prefix whole', () => {
    expect(toModelOptions([model('amazon/ergo', { name: 'Amazon Ergo' })])[0]).not.toHaveProperty('provider')
  })
})
