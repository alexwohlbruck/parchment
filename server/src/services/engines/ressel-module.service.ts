import { createHmac, randomBytes, timingSafeEqual } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { resolve } from 'node:path'

/**
 * Ressel's web module, kept on the server's data volume and in no image or
 * bundle: `<dir>/current` names the build in use, `<dir>/<build>/` holds its files.
 */
const moduleDir = () => process.env.RESSEL_MODULE_DIR || resolve(process.cwd(), 'data/engines/ressel')

const ENTRY = 'ressel.mjs'
const NAME = /^[a-z0-9_-]+(\.[a-z0-9_-]+)*$/i
const CONTENT_TYPES: Record<string, string> = {
  js: 'text/javascript',
  mjs: 'text/javascript',
  wasm: 'application/wasm',
  webp: 'image/webp',
  ttf: 'font/ttf',
  otf: 'font/otf',
  woff2: 'font/woff2',
}

const WEEK = 7 * 24 * 60 * 60 * 1000
/** Only this process signs and checks addresses; a restart hands out new ones. */
const key = randomBytes(32)

const sign = (userId: string, expires: string) =>
  createHmac('sha256', key).update(`${userId}\n${expires}`).digest('base64url')

/** Stays the same for a week, so the browser keeps what it loaded. */
export function signPass(userId: string, now = Date.now()) {
  const expires = ((Math.floor(now / WEEK) + 2) * WEEK).toString(36)
  return [Buffer.from(userId).toString('base64url'), expires, sign(userId, expires)].join('.')
}

/** The user a pass was signed for, or null when it is forged or out of date. */
export function readPass(pass: string, now = Date.now()) {
  const [user, expires, signature, ...rest] = pass.split('.')
  if (!user || !expires || !signature || rest.length) return null
  const userId = Buffer.from(user, 'base64url').toString()
  const expected = Buffer.from(sign(userId, expires))
  const given = Buffer.from(signature)
  if (given.length !== expected.length || !timingSafeEqual(given, expected)) return null
  return parseInt(expires, 36) > now ? userId : null
}

async function readOrNull(path: string) {
  return readFile(path).catch(() => null)
}

/** The path of the build in use for this user, or null when the server has none. */
export async function resselModulePath(userId: string) {
  const build = (await readOrNull(resolve(moduleDir(), 'current')))?.toString().trim()
  if (!build || !NAME.test(build)) return null
  if (!(await Bun.file(resolve(moduleDir(), build, ENTRY)).exists())) return null
  return `/engines/ressel/${signPass(userId)}/${build}/${ENTRY}`
}

/** One file of a build, such as `ressel.mjs` or `fonts/name.ttf`. */
export async function resselModuleFile(build: string, path: string) {
  const parts = path.split('/')
  const type = CONTENT_TYPES[path.split('.').pop() ?? '']
  if (!type || parts.length > 2 || ![build, ...parts].every(part => NAME.test(part))) return null
  const body = await readOrNull(resolve(moduleDir(), build, ...parts))
  return body && { body, type }
}
