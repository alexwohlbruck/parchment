#!/usr/bin/env node
/**
 * Smoke test for the production bundles: serves web/dist and fails unless
 * the app and the embed both start without an uncaught error and mount.
 *
 *   bun run build:ci && node scripts/check-bundle.mjs
 *
 * Why this exists apart from the e2e suite: the e2e suite runs against the
 * Vite dev server, which serves modules one by one in import order. The
 * production build merges modules into chunks, and a circular import can then
 * evaluate a module before something it reads at load time exists. On
 * 2026-12-17 user-cache.service built its sign-out list at module load; in the
 * embed bundle that ran before friends.store finished, threw "Cannot access
 * 'X4' before initialization", and the embed (and the globe on parchment.app)
 * was blank in production while every dev-server test passed. Only the built
 * bundle shows this.
 *
 * Runs in CI (bundle-smoke.yml) and in the Netlify build, so a bundle that
 * does not start is never published.
 */
import { spawn } from 'node:child_process'
import { chromium } from '@playwright/test'

const PORT = 4793
const BASE = `http://localhost:${PORT}`

/** Every page the build ships, with what "started" means for it. */
const PAGES = [
  {
    name: 'embed (parchment.app hero)',
    path: '/embed.html?lng=-150.4&lat=58.84&zoom=1.6&pitch=70&bearing=104.9&theme=dark&interactive=0&clouds=static&layers=default%3Agroup%3Adaynight',
    started: () => !!document.querySelector('#app canvas'),
  },
  {
    name: 'app',
    path: '/',
    started: () => (document.getElementById('app')?.children.length ?? 0) > 0,
  },
]

const server = spawn('npx', ['vite', 'preview', '--port', String(PORT), '--strictPort'], {
  stdio: ['ignore', 'pipe', 'inherit'],
})
const stop = () => server.kill()
process.on('exit', stop)

async function waitForServer() {
  for (let i = 0; i < 60; i++) {
    try {
      if ((await fetch(BASE)).ok) return
    } catch {}
    await new Promise(r => setTimeout(r, 500))
  }
  throw new Error(`vite preview did not come up on ${BASE}`)
}

await waitForServer()
const browser = await chromium.launch({ args: ['--use-angle=swiftshader', '--enable-unsafe-swiftshader'] })
let failed = false
for (const p of PAGES) {
  const page = await browser.newPage()
  const errors = []
  page.on('pageerror', e => errors.push(e.stack || String(e)))
  await page.goto(BASE + p.path, { waitUntil: 'load' })
  const started = await page
    .waitForFunction(p.started, null, { timeout: 30_000 })
    .then(() => true)
    .catch(() => false)
  // Anything thrown while the modules evaluate has happened by now.
  await page.waitForTimeout(1000)
  const problems = [...errors.map(e => `uncaught: ${e.split('\n').slice(0, 3).join('\n    ')}`)]
  if (!started) problems.push('did not mount')
  console.log(`${problems.length ? 'FAIL' : 'ok  '} ${p.name}${problems.length ? `\n  - ${problems.join('\n  - ')}` : ''}`)
  failed ||= problems.length > 0
  await page.close()
}
await browser.close()
stop()
process.exit(failed ? 1 : 0)
