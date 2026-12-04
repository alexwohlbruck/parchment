import { randomBytes } from 'node:crypto'

export function newPublicLinkToken(): string {
  return randomBytes(32).toString('base64url')
}
