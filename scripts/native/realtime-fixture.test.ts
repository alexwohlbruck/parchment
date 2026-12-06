import { afterAll, beforeAll, expect, test } from 'bun:test'
import { startFixture } from './realtime-fixture'

const upstream = Bun.serve({
  port: 0,
  fetch(req) {
    const authorized = req.headers.get('authorization') === 'Bearer good'
    if (new URL(req.url).pathname === '/realtime/stats') {
      return authorized ? Response.json({}) : Response.json({ message: 'Unauthorized' }, { status: 401 })
    }
    return Response.json({ path: new URL(req.url).pathname, authorized })
  },
})
const fixture = startFixture({ port: 0, upstream: `http://localhost:${upstream.port}`, quiet: true })
let base = ''

beforeAll(async () => {
  await fixture.ready
  base = `http://localhost:${fixture.port}`
})

afterAll(async () => {
  await fixture.stop()
  upstream.stop(true)
})

const post = (path: string, body: unknown = {}, token = 'good') =>
  fetch(`${base}${path}`, { method: 'POST', headers: { authorization: `Bearer ${token}` }, body: JSON.stringify(body) })

async function mintTicket() {
  const { ticket } = (await (await post('/realtime/ticket')).json()) as { ticket: string }
  return ticket
}

function open(ticket: string) {
  const ws = new WebSocket(`${base.replace('http', 'ws')}/realtime?ticket=${encodeURIComponent(ticket)}`)
  const messages: any[] = []
  ws.onmessage = (event) => messages.push(JSON.parse(String(event.data)))
  const opened = new Promise<void>((resolve, reject) => {
    ws.onopen = () => resolve()
    ws.onerror = () => reject(new Error('upgrade failed'))
  })
  const closed = new Promise<CloseEvent>((resolve) => (ws.onclose = resolve))
  return { ws, messages, opened, closed }
}

test('proxies other requests upstream', async () => {
  const res = await fetch(`${base}/users/me`, { headers: { authorization: 'Bearer good' } })
  expect(await res.json()).toEqual({ path: '/users/me', authorized: true })
})

test('mints tickets only for a session the upstream accepts', async () => {
  expect((await post('/realtime/ticket', {}, 'bad')).status).toBe(401)
})

test('delivers an emitted event, refuses a reused ticket, and closes with 4001', async () => {
  const ticket = await mintTicket()
  const socket = open(ticket)
  await socket.opened

  await post('/__fixture/emit', { event: 'integration:updated', payload: { integrationId: 'x' } })
  await Bun.sleep(50)
  expect(socket.messages).toHaveLength(1)
  expect(socket.messages[0]).toMatchObject({ event: 'integration:updated', payload: { integrationId: 'x' } })
  expect(socket.messages[0].id).toStartWith('evt_')

  await expect(open(ticket).opened).rejects.toThrow()

  await post('/__fixture/end-session')
  const closed = await socket.closed
  expect(closed.code).toBe(4001)
  expect(closed.reason).toBe('Session ended')
  expect((await post('/realtime/ticket')).status).toBe(401)
  await post('/__fixture/reject-tickets', { on: false })
})
