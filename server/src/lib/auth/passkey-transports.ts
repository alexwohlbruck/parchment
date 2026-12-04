import type { AuthenticatorTransportFuture } from '@simplewebauthn/types'

export function serializeTransports(transports?: string[]): string {
  return (transports ?? []).filter(Boolean).join(',')
}

export function parseTransports(raw: string): AuthenticatorTransportFuture[] {
  return raw.split(',').filter(Boolean) as AuthenticatorTransportFuture[]
}
