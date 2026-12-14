import { afterEach, describe, expect, mock, test } from 'bun:test'
import { OpenRouterIntegration } from './openrouter-integration'

const realFetch = globalThis.fetch

afterEach(() => {
  globalThis.fetch = realFetch
})

function captureRequestBody() {
  const bodies: any[] = []
  globalThis.fetch = mock(async (_url: string | URL | Request, init?: RequestInit) => {
    bodies.push(JSON.parse(String(init?.body)))
    return Response.json({ choices: [{ message: { role: 'assistant', content: 'ok' } }] })
  }) as unknown as typeof fetch
  return bodies
}

describe('OpenRouterIntegration.complete', () => {
  test('denies provider data collection and requires zero data retention', async () => {
    const bodies = captureRequestBody()
    const integration = new OpenRouterIntegration()
    integration.initialize({ apiKey: 'key', model: 'openai/gpt-5' })

    await integration.capabilities.languageModel!.complete({
      messages: [{ role: 'user', content: 'Coffee near me?' }],
      webSearch: { maxResults: 3 },
    })

    expect(bodies).toHaveLength(1)
    expect(bodies[0].provider).toEqual({ data_collection: 'deny', zdr: true })
  })
})
