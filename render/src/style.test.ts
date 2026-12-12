import { describe, it } from 'node:test'
import assert from 'node:assert/strict'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { loadWatchStyles, styleVersion, withOrigins } from './style.ts'

const files = { 'watch-light': { style: 'watch-light.aaa.json', background: '#f2f0eb' }, 'watch-dark': { style: 'watch-dark.bbb.json', background: '#202734' } }
const origins = { assets: 'https://map.example', tiles: 'http://barrelman:5001/tiles' }

describe('styleVersion', () => {
  it('changes with a style file or the data epoch, not with key order', () => {
    const base = styleVersion(files, '1')
    assert.match(base, /^[0-9a-f]{12}$/)
    assert.equal(styleVersion({ 'watch-dark': files['watch-dark'], 'watch-light': files['watch-light'] }, '1'), base)
    assert.notEqual(styleVersion(files, '2'), base)
    assert.notEqual(styleVersion({ ...files, 'watch-dark': { style: 'watch-dark.ccc.json', background: null } }, '1'), base)
  })
})

describe('withOrigins', () => {
  it('points the placeholders at Barrelman and the web origin', () => {
    const style = withOrigins('{"glyphs":"{{assets}}/fonts/{fontstack}/{range}.pbf","tiles":["{{tiles}}/basemap/{z}/{x}/{y}"]}', origins)
    assert.deepEqual(style, { glyphs: 'https://map.example/fonts/{fontstack}/{range}.pbf', tiles: ['http://barrelman:5001/tiles/basemap/{z}/{x}/{y}'] })
  })
})

describe('loadWatchStyles', () => {
  it('reads the watch styles the manifest lists', async () => {
    const bodies: Record<string, string> = {
      'https://map.example/styles/v1/manifest.json': JSON.stringify({ watchStyles: files }),
      'https://map.example/styles/v1/watch-light.aaa.json': '{"name":"light","sprite":"{{assets}}/s"}',
      'https://map.example/styles/v1/watch-dark.bbb.json': '{"name":"dark"}',
    }
    const fetchImpl = (async (url: string) => new Response(bodies[url] ?? 'missing', { status: bodies[url] ? 200 : 404 })) as typeof fetch
    const styles = await loadWatchStyles(origins, '1', fetchImpl)
    assert.equal(styles.version, styleVersion(files, '1'))
    assert.deepEqual(styles.variants['watch-light'], { style: { name: 'light', sprite: 'https://map.example/s' }, background: '#f2f0eb' })
  })

  it('reads an export on disk when given one', async () => {
    const dir = await mkdtemp(join(tmpdir(), 'render-styles-'))
    try {
      await writeFile(join(dir, 'manifest.json'), JSON.stringify({ watchStyles: files }))
      await writeFile(join(dir, 'watch-light.aaa.json'), '{"name":"light"}')
      await writeFile(join(dir, 'watch-dark.bbb.json'), '{"glyphs":"{{assets}}/fonts"}')
      const styles = await loadWatchStyles({ ...origins, stylesDir: dir }, '1', (() => assert.fail('fetched')) as typeof fetch)
      assert.deepEqual(styles.variants['watch-dark'].style, { glyphs: 'https://map.example/fonts' })
    } finally {
      await rm(dir, { recursive: true, force: true })
    }
  })

  it('fails when the manifest has no watch styles', async () => {
    const fetchImpl = (async () => Response.json({ styles: {} })) as unknown as typeof fetch
    await assert.rejects(loadWatchStyles(origins, '1', fetchImpl), /no watch styles/)
  })
})
