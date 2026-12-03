import { describe, test, expect, mock, beforeEach } from 'bun:test'
import { authMockModule, resetAuth } from '../../test/auth-mock'
import { createTestApp, req } from '../../test/app'
import { DEFAULT_ASK_PREFERENCES } from '../../types/ask-preferences.types'
import type { ChatRequest, LanguageModelCapability } from '../../types/language-model.types'

const requests: ChatRequest[] = []
const model: LanguageModelCapability = {
  async complete(request) {
    requests.push(request)
    return {
      message: {
        role: 'assistant',
        content: null,
        tool_calls: [{ id: 'a', type: 'function', function: { name: 'answer', arguments: '{"text":"ok","places":[]}' } }],
      },
    }
  },
}

mock.module('../../middleware/auth.middleware', () => authMockModule())
const preferences = { ...(await import('../../services/user/user-preferences.service')) }
const usage = { ...(await import('../../services/ask/ask-usage.service')) }
const access = { ...(await import('../../services/ask/ask-model.service')) }

mock.module('../../services/ask/ask-model.service', () => ({
  ...access,
  resolveAskAccess: async () => ({ allowed: true, model, keySource: 'own' }),
}))
mock.module('../../services/user/user-preferences.service', () => ({
  ...preferences,
  getAskPreferences: async () => DEFAULT_ASK_PREFERENCES,
}))
mock.module('../../services/ask/ask-usage.service', () => ({
  ...usage,
  recordAskQuestion: async () => {},
}))

const ask = (await import('./ask.controller')).default
const app = createTestApp(ask)

async function asked(body: object) {
  const res = await req(app).post('/ask', { body })
  expect(res.status).toBe(200)
  const [first] = requests
  return {
    question: first.messages.findLast((message) => message.role === 'user')?.content,
    tools: first.tools?.map((tool) => tool.function.name) ?? [],
  }
}

beforeEach(() => {
  resetAuth()
  requests.length = 0
})

describe('POST /ask', () => {
  test('hands a plain question to the model as asked, without the web place lookup', async () => {
    const { question, tools } = await asked({ question: 'cafes open late' })

    expect(question).toBe('cafes open late')
    expect(tools).not.toContain('find_place_on_web')
  })

  test('turns a Find on web question into the lookup task', async () => {
    const { question, tools } = await asked({ question: 'cafe wands', skill: 'find-on-web' })

    expect(question).toContain('"cafe wands" isn\'t on the map')
    expect(tools).toContain('find_place_on_web')
  })
})
