import * as ed from '@noble/ed25519'
import { sha512 } from '@noble/hashes/sha2.js'

// Configure ed25519 to use sha512
ed.hashes.sha512 = (...m) => sha512(ed.etc.concatBytes(...m))

export { ed }
