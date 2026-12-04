import { cors, HTTPMethod } from '@elysiajs/cors'
import { clientHostname, clientOrigin } from './origins.config'

type CORSConfig = Parameters<typeof cors>[0]

const allowedMethods: HTTPMethod[] = [
  'GET',
  'POST',
  'PUT',
  'DELETE',
  'PATCH',
  'HEAD',
  'OPTIONS',
]

// Tauri webviews load from these origins in every build mode: `tauri://localhost`
// on Apple, Windows and Linux, `http(s)://tauri.localhost` on Android.
const tauriOrigins = [
  'tauri://localhost',
  'http://tauri.localhost',
  'https://tauri.localhost',
]

// Development only: localhost on any port, the Android emulator's host alias,
// the deployed client pointed at a local API, and tailnet-hosted previews.
const devOriginMatchers =
  process.env.NODE_ENV !== 'production'
    ? [
        /^https?:\/\/(localhost|127\.0\.0\.1|10\.0\.2\.2)(:\d+)?$/,
        /^https:\/\/([a-z0-9-]+\.)*parchment\.app$/,
        /^https?:\/\/([a-z0-9-]+\.)+ts\.net(:\d+)?$/,
        /^http:\/\/100\.\d{1,3}\.\d{1,3}\.\d{1,3}(:\d+)?$/,
      ]
    : []

const corsConfig: CORSConfig = {
  origin: [clientOrigin!, clientHostname, ...tauriOrigins, ...devOriginMatchers],
  credentials: true,
  allowedHeaders: [
    'Content-Type',
    'Authorization',
    'Set-Cookie',
    'X-Requested-With',
    'Accept',
    // Per-request credentials for `scheme: 'user-e2ee'` integrations; the preflight rejects them otherwise.
    'X-Integration-Endpoint',
    'X-Integration-Token',
  ],
  exposeHeaders: '*',
  methods: allowedMethods,
}

export default corsConfig
