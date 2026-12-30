import { describe, expect, test } from 'bun:test'
import { releaseWhenDone } from './release-when-done'

describe('releaseWhenDone', () => {
  test('releases once the body has been read', async () => {
    let released = 0
    const res = releaseWhenDone(new Response('abc', { status: 206, headers: { 'Content-Range': 'bytes 0-2/9' } }), () => released++)
    expect(released).toBe(0)
    expect(res.status).toBe(206)
    expect(res.headers.get('content-range')).toBe('bytes 0-2/9')
    expect(await res.text()).toBe('abc')
    expect(released).toBe(1)
  })

  test('releases when the client goes away mid-download', async () => {
    let released = 0
    const source = new ReadableStream({ pull: (c) => c.enqueue(new Uint8Array(1024)) })
    const res = releaseWhenDone(new Response(source), () => released++)
    const reader = res.body!.getReader()
    await reader.read()
    await reader.cancel()
    expect(released).toBe(1)
  })

  test('releases at once when there is no body', () => {
    let released = 0
    releaseWhenDone(new Response(null, { status: 416 }), () => released++)
    expect(released).toBe(1)
  })
})
