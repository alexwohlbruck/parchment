import * as ed from '@noble/ed25519'
import { sha512 } from '@noble/hashes/sha2.js'

// noble/ed25519 ships without a hash; its synchronous API needs one set once.
ed.hashes.sha512 = (...m) => sha512(ed.etc.concatBytes(...m))

export { ed }
