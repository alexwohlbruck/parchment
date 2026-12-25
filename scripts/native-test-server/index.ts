import { appendFileSync } from 'node:fs'
import { parseArgs } from 'node:util'
import { DEFAULT_TOKEN, revokedPermissions } from './account'
import { FIXTURE_SEED_HEX } from './identity'
import { handle } from './server'
import { configurePhotorealistic } from './modules/photorealistic'
import { useMultimodalTrips, usePlanVariant } from './fixtures/places'
import { PLAN_VARIANTS, type PlanVariant } from './fixtures/plan-variants'

const { values } = parseArgs({
  args: Bun.argv.slice(2),
  options: {
    port: { type: 'string', default: '8790' },
    host: { type: 'string', default: '::' },
    offline: { type: 'boolean', default: false },
    raster: { type: 'string' },
    quiet: { type: 'boolean', default: false },
    writes: { type: 'string' },
    'google-key-file': { type: 'string' },
    'google-root-limit': { type: 'string', default: '3' },
    revoke: { type: 'string' },
    multimodal: { type: 'boolean', default: false },
    plan: { type: 'string' },
  },
})

const googleKeyFile = values['google-key-file']
configurePhotorealistic({
  googleKey: googleKeyFile ? await Bun.file(googleKeyFile).text() : null,
  googleRootLimit: Number(values['google-root-limit']),
})

if (values.multimodal) useMultimodalTrips()
if (values.plan && !PLAN_VARIANTS.includes(values.plan as PlanVariant)) throw new Error(`--plan is one of ${PLAN_VARIANTS.join(', ')}`)
usePlanVariant(values.plan as PlanVariant | undefined)

for (const id of values.revoke?.split(',') ?? []) revokedPermissions.add(id.trim())

const port = Number(values.port)
const writes = values.writes
const onWrite = writes
  ? (method: string, path: string, body: unknown) =>
      appendFileSync(writes, `${JSON.stringify({ at: new Date().toISOString(), method, path, body })}\n`)
  : undefined
const log = values.quiet ? undefined : (line: string) => console.log(`${new Date().toISOString().slice(11, 19)} ${line}`)

Bun.serve({
  port,
  hostname: values.host,
  idleTimeout: 120,
  fetch(req, server) {
    // The realtime socket opens and stays quiet: no live pushes, and no reconnect loop in the app.
    if (new URL(req.url).pathname === '/realtime' && server.upgrade(req)) return undefined
    return handle(req, { offline: values.offline, raster: values.raster, log, onWrite })
  },
  websocket: { message() {} },
})

console.log(`Native test server on http://localhost:${port}${values.offline ? ' (offline)' : ''}
  session token  ${DEFAULT_TOKEN}   (any bearer token is accepted)
  fixture seed   ${FIXTURE_SEED_HEX}
  3D tiles       ${googleKeyFile ? `Google, at most ${values['google-root-limit']} root sessions` : "the MapLibre fork's Charlotte fixture"}
  iOS / Mac      -parchment-selected-server http://localhost:${port} -session-token ${DEFAULT_TOKEN} -fixture-seed ${FIXTURE_SEED_HEX}
  Android        --es server http://10.0.2.2:${port} --es session-token ${DEFAULT_TOKEN} --es fixture-seed ${FIXTURE_SEED_HEX}`)
