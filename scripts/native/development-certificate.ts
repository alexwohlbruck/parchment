// A short-lived Apple Development certificate for one CI run. Automatic signing archives with a development identity
// before export re-signs for distribution; without one in the keychain, Xcode mints a certificate per runner whose key
// is lost with the runner. CI creates one from a fresh CSR and revokes it when the job ends.
//   bun scripts/native/development-certificate.ts create --csr request.pem --out certificate.cer   (prints its id)
//   bun scripts/native/development-certificate.ts revoke --id <id>
import { readFileSync, writeFileSync } from 'node:fs'
import { ascToken } from './testflight-notes'

const API = 'https://api.appstoreconnect.apple.com/v1/certificates'

export function certificateRequest(csrPem: string) {
  return { data: { type: 'certificates', attributes: { certificateType: 'DEVELOPMENT', csrContent: csrPem.trim() } } }
}

async function main() {
  const [command, ...args] = process.argv.slice(2)
  const arg = (name: string) => {
    const value = args[args.indexOf(`--${name}`) + 1]
    if (!args.includes(`--${name}`) || !value) throw new Error(`--${name} is required`)
    return value
  }
  const env = (name: string) => process.env[name] || (() => { throw new Error(`${name} is not set`) })()
  const auth = { Authorization: `Bearer ${ascToken(env('ASC_KEY_ID'), env('ASC_ISSUER_ID'), readFileSync(env('ASC_KEY_PATH'), 'utf8'))}` }

  if (command === 'create') {
    const res = await fetch(API, {
      method: 'POST',
      headers: { ...auth, 'Content-Type': 'application/json' },
      body: JSON.stringify(certificateRequest(readFileSync(arg('csr'), 'utf8'))),
    })
    if (!res.ok) throw new Error(`Creating the certificate: ${res.status} ${await res.text()}`)
    const { data } = (await res.json()) as { data: { id: string; attributes: { certificateContent: string } } }
    writeFileSync(arg('out'), Buffer.from(data.attributes.certificateContent, 'base64'))
    console.log(data.id)
  } else if (command === 'revoke') {
    const res = await fetch(`${API}/${arg('id')}`, { method: 'DELETE', headers: auth })
    if (!res.ok && res.status !== 404) throw new Error(`Revoking the certificate: ${res.status} ${await res.text()}`)
  } else {
    throw new Error('Usage: development-certificate.ts create|revoke …')
  }
}

if (import.meta.main) await main()
