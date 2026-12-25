import {
  deriveAllKeys,
  derivePersonalKey,
  exportPublicKey,
  PERSONAL_KEY_CONTEXT,
} from '../../web/src/lib/identity/key-derivation'
import { encryptEnvelopeString } from '../../web/src/lib/identity/crypto-envelope'
import { USER } from './account'

/** Launch the apps with `-fixture-seed` / `--es fixture-seed` set to this, so they open what the server seals. */
export const FIXTURE_SEED_HEX = '7061726368656e742d6e61746976652d746573742d7365727665722d73656564'
export const fixtureSeed = Uint8Array.from(FIXTURE_SEED_HEX.match(/../g)!.map((byte) => parseInt(byte, 16)))

export const KM_VERSION = 1
const keys = deriveAllKeys(fixtureSeed)
export const signingKey = exportPublicKey(keys.signing.publicKey)
export const encryptionKey = exportPublicKey(keys.encryption.publicKey)

/** A personal blob as `GET /users/me/blobs/:type` sends it, sealed as `personal-blob.service.ts` seals it. */
export function sealBlob(blobType: string, value: unknown) {
  return {
    encryptedBlob: encryptEnvelopeString({
      plaintext: JSON.stringify(value),
      key: derivePersonalKey(fixtureSeed),
      aad: { userId: USER.id, recordType: 'personal-blob', recordId: blobType, keyContext: PERSONAL_KEY_CONTEXT },
    }),
    nonce: '',
    kmVersion: KM_VERSION,
    updatedAt: new Date().toISOString(),
  }
}
