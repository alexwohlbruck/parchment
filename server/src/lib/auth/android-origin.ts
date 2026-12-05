/** The WebAuthn origin Android's Credential Manager reports for an app signed with this certificate. */
export function androidAppOrigin(certSha256: string): string {
  const hex = certSha256.replace(/:/g, '').trim()
  if (!/^[0-9a-fA-F]{64}$/.test(hex)) {
    throw new Error(`Not a SHA-256 certificate fingerprint: ${certSha256}`)
  }
  return `android:apk-key-hash:${Buffer.from(hex, 'hex').toString('base64url')}`
}

/** Parses a comma-separated list of fingerprints into app origins. */
export function androidAppOrigins(list: string | undefined): string[] {
  return (list ?? '')
    .split(',')
    .map(entry => entry.trim())
    .filter(Boolean)
    .map(androidAppOrigin)
}
