import { describe, expect, test } from 'bun:test'
import { Elysia, t } from 'elysia'
import { AskSkillSchema } from './ask-api.types'

const app = new Elysia().post('/', ({ body }) => body, {
  body: t.Object({ question: t.String(), skill: t.Optional(AskSkillSchema) }),
})

const post = (body: object) =>
  app.handle(
    new Request('http://localhost/', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
    }),
  )

describe('AskSkillSchema', () => {
  test('leaves a question without a skill as a plain question', async () => {
    expect(await (await post({ question: 'cafes open late' })).json()).toEqual({ question: 'cafes open late' })
  })

  test('accepts a known skill and rejects an unknown one', async () => {
    expect((await post({ question: 'cafe wands', skill: 'find-on-web' })).status).toBe(200)
    expect((await post({ question: 'cafe wands', skill: 'nope' })).status).toBe(422)
  })
})
