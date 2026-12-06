// Realtime fixture for the native apps (docs/native/features/13a-data-layer.md). Mints tickets at
// POST /realtime/ticket, serves WS /realtime?ticket=, and proxies every other request upstream.
//   bun scripts/native/realtime-fixture.ts [--port 5055] [--upstream http://localhost:5000] [--no-auth]
// --no-auth mints tickets without checking the session against the upstream.
// Control (JSON bodies):
//   GET  /__fixture/state                                  sockets and flags
//   POST /__fixture/emit { event, payload }                frame to every socket
//   POST /__fixture/close { code?, reason? }               close frame to every socket (default 1000)
//   POST /__fixture/end-session                            close 4001 "Session ended", then reject tickets
//   POST /__fixture/drop                                   cut every socket without a close frame
//   POST /__fixture/stall { on? }                          stop answering pings and sending anything
//   POST /__fixture/reject-upgrades { on }                 answer upgrades with 401
//   POST /__fixture/reject-tickets { on }                  answer the ticket call with 401
//   POST /__fixture/echo-mode { status?, delayMs? }        how POST /__fixture/echo answers
import { connect, createServer, type Socket } from 'node:net'
import { createHash, randomUUID } from 'node:crypto'
import { mintTicket, redeemTicket } from '../../server/src/services/realtime/ticket.service'
import { SESSION_ENDED_CLOSE_CODE } from '../../server/src/services/realtime/registry.service'
import type { RealtimeEvent } from '../../server/src/services/realtime/event-bus.service'

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11'
const SERVER_PING_AFTER_MS = 60_000
const IDLE_TIMEOUT_MS = 120_000
const OP = { continuation: 0, text: 1, binary: 2, close: 8, ping: 9, pong: 10 } as const

interface Client {
  id: number
  socket: Socket
  lastSeen: number
  pinged: boolean
  closing: boolean
}

export interface FixtureOptions {
  port?: number
  upstream?: string
  authCheck?: boolean
  quiet?: boolean
}

export function startFixture({ port = 5055, upstream = 'http://localhost:5000', authCheck = true, quiet = false }: FixtureOptions = {}) {
  const clients = new Map<number, Client>()
  const flags = { stalled: false, rejectUpgrades: false, rejectTickets: false }
  const echo = { status: 200, delayMs: 0 }
  let nextId = 1
  const log = (...args: unknown[]) => quiet || console.log(new Date().toISOString(), ...args)

  function send(client: Client, opcode: number, payload = Buffer.alloc(0)) {
    const len = payload.length
    const head = Buffer.alloc(len < 126 ? 2 : len < 65536 ? 4 : 10)
    head[0] = 0x80 | opcode
    if (len < 126) head[1] = len
    else if (len < 65536) (head[1] = 126), head.writeUInt16BE(len, 2)
    else (head[1] = 127), head.writeBigUInt64BE(BigInt(len), 2)
    client.socket.write(Buffer.concat([head, payload]))
  }

  function close(client: Client, code: number, reason: string) {
    if (client.closing) return
    client.closing = true
    const body = Buffer.alloc(2 + Buffer.byteLength(reason))
    body.writeUInt16BE(code)
    body.write(reason, 2)
    send(client, OP.close, body)
    log(`#${client.id} close sent ${code} "${reason}"`)
    setTimeout(() => client.socket.destroy(), 2000).unref()
  }

  function onFrame(client: Client, opcode: number, data: Buffer) {
    client.lastSeen = Date.now()
    client.pinged = false
    if (opcode === OP.text) log(`#${client.id} frame ${data}`)
    else if (opcode === OP.binary) log(`#${client.id} binary frame, ${data.length} bytes`)
    else if (opcode === OP.pong) log(`#${client.id} pong`)
    else if (opcode === OP.ping) {
      log(`#${client.id} ping${flags.stalled ? ' (stalled, no pong)' : ''}`)
      if (!flags.stalled) send(client, OP.pong, data)
    } else if (opcode === OP.close) {
      const code = data.length >= 2 ? data.readUInt16BE(0) : 1005
      log(`#${client.id} close received ${code} "${data.subarray(2)}"`)
      if (!client.closing) send(client, OP.close, data.subarray(0, 2))
      client.socket.end()
    }
  }

  function attach(socket: Socket, rest: Buffer) {
    const client: Client = { id: nextId++, socket, lastSeen: Date.now(), pinged: false, closing: false }
    clients.set(client.id, client)
    let buffer = Buffer.alloc(0)
    let fragments: { opcode: number; parts: Buffer[] } | null = null
    const read = (chunk: Buffer) => {
      buffer = Buffer.concat([buffer, chunk])
      while (buffer.length >= 2) {
        const fin = (buffer[0] & 0x80) !== 0
        const opcode = buffer[0] & 0x0f
        const masked = (buffer[1] & 0x80) !== 0
        let len = buffer[1] & 0x7f
        let offset = 2
        if (len === 126) {
          if (buffer.length < 4) return
          len = buffer.readUInt16BE(2)
          offset = 4
        } else if (len === 127) {
          if (buffer.length < 10) return
          len = Number(buffer.readBigUInt64BE(2))
          offset = 10
        }
        const mask = masked ? buffer.subarray(offset, offset + 4) : null
        if (mask) offset += 4
        if (buffer.length < offset + len) return
        const data = Buffer.from(buffer.subarray(offset, offset + len))
        if (mask) for (let i = 0; i < data.length; i++) data[i] ^= mask[i % 4]
        buffer = buffer.subarray(offset + len)
        if (opcode >= OP.close) onFrame(client, opcode, data)
        else if (!fin) (fragments ??= { opcode, parts: [] }).parts.push(data)
        else if (opcode === OP.continuation && fragments) {
          onFrame(client, fragments.opcode, Buffer.concat([...fragments.parts, data]))
          fragments = null
        } else onFrame(client, opcode, data)
      }
    }
    socket.on('data', read)
    socket.on('close', () => {
      clients.delete(client.id)
      log(`#${client.id} disconnected`)
    })
    log(`#${client.id} open`)
    if (rest.length) read(rest)
  }

  function upgrade(socket: Socket, target: string, headers: Map<string, string>, rest: Buffer) {
    const url = new URL(target, 'http://fixture')
    const ticket = url.searchParams.get('ticket')
    log(`upgrade ${url.pathname} ticket=${ticket}`)
    const refuse = (status: string, message: string) =>
      socket.end(`HTTP/1.1 ${status}\r\nContent-Length: ${Buffer.byteLength(message)}\r\nConnection: close\r\n\r\n${message}`)
    if (url.pathname.replace(/\/$/, '') !== '/realtime') return refuse('404 Not Found', 'Not found')
    if (flags.rejectUpgrades || !ticket || !redeemTicket(ticket)) return refuse('401 Unauthorized', 'Invalid or expired ticket')
    const accept = createHash('sha1').update(`${headers.get('sec-websocket-key')}${WS_GUID}`).digest('base64')
    socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`)
    attach(socket, rest)
  }

  const heartbeat = setInterval(() => {
    const now = Date.now()
    for (const client of clients.values()) {
      if (now - client.lastSeen >= IDLE_TIMEOUT_MS) {
        log(`#${client.id} idle for ${IDLE_TIMEOUT_MS / 1000} s, dropping`)
        client.socket.destroy()
      } else if (!flags.stalled && !client.pinged && now - client.lastSeen >= SERVER_PING_AFTER_MS) {
        client.pinged = true
        send(client, OP.ping)
        log(`#${client.id} server ping`)
      }
    }
  }, 5000)

  function emit(event: string, payload: unknown) {
    const envelope: Partial<RealtimeEvent> =
      event === 'transit:vehicles' ? { event, payload } : { id: `evt_${randomUUID()}`, event, timestamp: new Date().toISOString(), payload }
    if (flags.stalled) {
      log(`emit ${event} dropped (stalled)`)
      return 0
    }
    const frame = Buffer.from(JSON.stringify(envelope))
    for (const client of clients.values()) send(client, OP.text, frame)
    log(`emit ${event} to ${clients.size} socket(s)`)
    return clients.size
  }

  const state = () => ({ sockets: clients.size, ...flags, echo })

  function control(action: string, body: Record<string, any>) {
    switch (action) {
      case 'state':
        return state()
      case 'emit':
        if (typeof body.event !== 'string') throw new Error('event is required')
        return { sent: emit(body.event, body.payload ?? {}) }
      case 'close':
        for (const client of clients.values()) close(client, body.code ?? 1000, body.reason ?? '')
        return state()
      case 'end-session':
        flags.rejectTickets = true
        for (const client of clients.values()) close(client, SESSION_ENDED_CLOSE_CODE, 'Session ended')
        return state()
      case 'drop':
        for (const client of clients.values()) client.socket.destroy()
        return state()
      case 'stall':
        flags.stalled = body.on ?? true
        return state()
      case 'reject-upgrades':
        flags.rejectUpgrades = !!body.on
        return state()
      case 'reject-tickets':
        flags.rejectTickets = !!body.on
        return state()
      case 'echo-mode':
        Object.assign(echo, { status: body.status ?? 200, delayMs: body.delayMs ?? 0 })
        return state()
    }
    throw new Error(`unknown control ${action}`)
  }

  async function mint(req: Request): Promise<Response> {
    if (flags.rejectTickets) return Response.json({ message: 'Unauthorized' }, { status: 401 })
    if (authCheck) {
      const headers = new Headers()
      for (const name of ['authorization', 'cookie']) if (req.headers.has(name)) headers.set(name, req.headers.get(name)!)
      const check = await fetch(`${upstream}/realtime/stats`, { headers }).catch(() => null)
      if (!check) return Response.json({ message: `Upstream ${upstream} unreachable` }, { status: 502 })
      if (check.status === 401) return new Response(check.body, check)
    }
    const ticket = mintTicket('fixture-user', 'fixture-session')
    log(`ticket ${ticket.ticket}`)
    return Response.json(ticket)
  }

  async function proxy(req: Request, url: URL): Promise<Response> {
    const headers = new Headers(req.headers)
    headers.delete('host')
    const body = ['GET', 'HEAD'].includes(req.method) ? undefined : await req.arrayBuffer()
    const res = await fetch(`${upstream}${url.pathname}${url.search}`, { method: req.method, headers, body, redirect: 'manual' }).catch(() => null)
    if (!res) return Response.json({ message: `Upstream ${upstream} unreachable` }, { status: 502 })
    const out = new Headers(res.headers)
    out.delete('content-encoding')
    out.delete('content-length')
    return new Response(res.body, { status: res.status, headers: out })
  }

  async function handle(req: Request): Promise<Response> {
    const url = new URL(req.url)
    try {
      if (url.pathname === '/__fixture/echo') {
        const body = await req.text()
        await Bun.sleep(echo.delayMs)
        log(`echo ${echo.status} ${body}`)
        return echo.status < 400 ? new Response(body || '{}', { headers: { 'content-type': 'application/json' } }) : Response.json({ message: 'Fixture echo error' }, { status: echo.status })
      }
      if (url.pathname.startsWith('/__fixture/')) {
        const body = req.method === 'POST' ? await req.json().catch(() => ({})) : {}
        return Response.json(control(url.pathname.slice('/__fixture/'.length), body))
      }
      if (req.method === 'POST' && url.pathname === '/realtime/ticket') return await mint(req)
      return await proxy(req, url)
    } catch (err) {
      return Response.json({ message: (err as Error).message }, { status: 400 })
    }
  }

  // Bun.serve answers pings itself and node:http upgrade sockets can't write in Bun, so a raw TCP front
  // takes WebSocket upgrades and pipes every other connection to an internal HTTP server.
  // Connection: close sends every request back through the front, so a reused connection can't miss an upgrade.
  const http = Bun.serve({
    hostname: '127.0.0.1',
    port: 0,
    fetch: async (req) => {
      const res = await handle(req)
      res.headers.set('connection', 'close')
      return res
    },
  })

  const front = createServer((socket) => {
    let head = Buffer.alloc(0)
    socket.on('error', () => {})
    const onData = (chunk: Buffer) => {
      head = Buffer.concat([head, chunk])
      const end = head.indexOf('\r\n\r\n')
      if (end < 0 && head.length < 65536) return
      socket.off('data', onData)
      const [requestLine = '', ...lines] = head.subarray(0, Math.max(end, 0)).toString().split('\r\n')
      const headers = new Map(lines.map((line) => [line.slice(0, line.indexOf(':')).trim().toLowerCase(), line.slice(line.indexOf(':') + 1).trim()]))
      if (headers.get('upgrade')?.toLowerCase() === 'websocket') return upgrade(socket, requestLine.split(' ')[1] ?? '/', headers, head.subarray(end + 4))
      socket.pause()
      const inner = connect(http.port!, '127.0.0.1', () => {
        inner.write(head)
        socket.pipe(inner)
      })
      inner.on('error', () => socket.destroy())
      inner.pipe(socket)
    }
    socket.on('data', onData)
  })

  const ready = new Promise<void>((resolve) => front.listen(port, resolve))
  log(`realtime fixture on port ${port}, proxying ${upstream}`)

  return {
    ready,
    get port() {
      const address = front.address()
      return typeof address === 'object' && address ? address.port : port
    },
    async stop() {
      clearInterval(heartbeat)
      for (const client of clients.values()) client.socket.destroy()
      http.stop(true)
      await new Promise((resolve) => front.close(resolve))
    },
  }
}

if (import.meta.main) {
  const args = process.argv.slice(2)
  const flag = (name: string) => {
    const i = args.indexOf(`--${name}`)
    return i >= 0 ? args[i + 1] : undefined
  }
  startFixture({
    port: Number(flag('port') ?? 5055),
    upstream: (flag('upstream') ?? 'http://localhost:5000').replace(/\/$/, ''),
    authCheck: !args.includes('--no-auth'),
  })
}
