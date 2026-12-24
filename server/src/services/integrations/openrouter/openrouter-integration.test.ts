import { afterEach, describe, expect, mock, test } from 'bun:test'
import { OpenRouterIntegration } from './openrouter-integration'

const realFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = realFetch
})

async function sentBody(config: Record<string, string>) {
  const fetchMock = mock(async () =>
    Response.json({ choices: [{ message: { role: 'assistant', content: 'ok' } }] }),
  )
  globalThis.fetch = fetchMock as unknown as typeof fetch
  const integration = new OpenRouterIntegration()
  integration.initialize({ apiKey: 'key', ...config })
  await integration.capabilities.languageModel!.complete({ messages: [{ role: 'user', content: 'hi' }] })
  const [, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
  return JSON.parse(init.body as string)
}

describe('OpenRouterIntegration', () => {
  test('asks Muse Ember to think as little as it can by default', async () => {
    const body = await sentBody({})
    expect(body.model).toBe('meta/muse-ember-1.1')
    expect(body.reasoning).toEqual({ effort: 'minimal' })
  })

  test('uses the configured model and thinking', async () => {
    const body = await sentBody({ model: 'anthropic/claude-haiku-5.5', reasoningEffort: 'medium' })
    expect(body.model).toBe('anthropic/claude-haiku-5.5')
    expect(body.reasoning).toEqual({ effort: 'medium' })
  })
})
