import type { Passkey } from '../schema/passkeys.schema'

/** A passkey as its owner sees it: never the public key or signature counter. */
export type PasskeySummary = Pick<Passkey, 'id' | 'name' | 'deviceType' | 'backedUp' | 'createdAt'>
