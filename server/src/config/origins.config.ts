import { androidAppOrigins } from '../lib/auth/android-origin'

export const serverOrigin = process.env.SERVER_ORIGIN
export const clientOrigin = process.env.CLIENT_ORIGIN

export const hostname = (origin: string) => origin.replace(/(^\w+:|^)\/\//, '')

export const serverHostname = hostname(serverOrigin!)
export const clientHostname = hostname(clientOrigin!)

/** Origins a passkey ceremony may come from: the web client and the signed Android app. */
export const passkeyOrigins = [
  clientOrigin!,
  ...androidAppOrigins(process.env.ANDROID_SIGNING_CERT_SHA256),
]
