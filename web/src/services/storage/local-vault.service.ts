import {
  decryptEnvelopeWithCryptoKey,
  encryptEnvelopeWithCryptoKey,
  type AAD,
} from '@/lib/identity/crypto-envelope'
import { base64ToBytes, bytesToBase64 } from '@/lib/identity/base64'

// Decrypted account data is sealed under a random, non-extractable per-account key kept in
// IndexedDB; deleting the key at sign-out leaves every sealed value unreadable.

const DB_NAME = 'parchment-vault'
const KEY_STORE = 'keys'
const KEY_CONTEXT = 'parchment-local-vault-v1'
export const SEALED_PREFIX = 'sealed:v1:'

let keys = new Map<string, Promise<CryptoKey>>()
let generation = 0
const writeVersions = new Map<string, number>()

function settle<T>(request: IDBRequest<T>): Promise<T> {
  return new Promise((resolve, reject) => {
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

function openDatabase(): Promise<IDBDatabase> {
  const request = indexedDB.open(DB_NAME, 1)
  request.onupgradeneeded = () => request.result.createObjectStore(KEY_STORE)
  return settle(request)
}

function generateKey(): Promise<CryptoKey> {
  return crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, [
    'encrypt',
    'decrypt',
  ])
}

async function loadOrCreateKey(userId: string): Promise<CryptoKey> {
  let db: IDBDatabase
  try {
    db = await openDatabase()
  } catch {
    // No IndexedDB (some private modes): seal for this page's lifetime only.
    return generateKey()
  }
  try {
    const store = () => db.transaction(KEY_STORE, 'readwrite').objectStore(KEY_STORE)
    const existing = await settle<CryptoKey | undefined>(store().get(userId))
    if (existing) return existing
    const key = await generateKey()
    try {
      await settle(store().add(key, userId))
      return key
    } catch {
      // Another tab made the key first.
      return (await settle<CryptoKey | undefined>(store().get(userId))) ?? key
    }
  } finally {
    db.close()
  }
}

function vaultKey(userId: string): Promise<CryptoKey> {
  let key = keys.get(userId)
  if (!key) {
    key = loadOrCreateKey(userId)
    keys.set(userId, key)
  }
  return key
}

function aadFor(userId: string, storageKey: string): AAD {
  return {
    userId,
    recordType: 'local-vault',
    recordId: `localStorage:${storageKey}`,
    keyContext: KEY_CONTEXT,
  }
}

function nextWriteVersion(storageKey: string): number {
  const version = (writeVersions.get(storageKey) ?? 0) + 1
  writeVersions.set(storageKey, version)
  return version
}

/** Seal `value` into localStorage. A later write or removal of the same key wins. */
export async function writeSealed(userId: string, storageKey: string, value: unknown): Promise<void> {
  const version = nextWriteVersion(storageKey)
  const startedIn = generation
  const envelope = await encryptEnvelopeWithCryptoKey({
    plaintext: new TextEncoder().encode(JSON.stringify(value)),
    key: await vaultKey(userId),
    aad: aadFor(userId, storageKey),
  })
  if (startedIn !== generation || writeVersions.get(storageKey) !== version) return
  try {
    localStorage.setItem(storageKey, SEALED_PREFIX + bytesToBase64(envelope))
  } catch {
    // Quota or private mode: the data is still in memory and on the server.
  }
}

export function removeSealed(storageKey: string): void {
  nextWriteVersion(storageKey)
  try {
    localStorage.removeItem(storageKey)
  } catch {
    // No storage in this environment.
  }
}

/**
 * Read a sealed value. A plaintext value from before sealing is passed through
 * `fromPlaintext`, sealed in place, and returned. Anything that won't open is
 * deleted and reads as missing.
 */
export async function readSealed<T>(
  userId: string,
  storageKey: string,
  fromPlaintext: (parsed: unknown) => T | null = parsed => parsed as T,
): Promise<T | null> {
  const raw = localStorage.getItem(storageKey)
  if (raw === null) return null

  if (!raw.startsWith(SEALED_PREFIX)) {
    let value: T | null = null
    try {
      value = fromPlaintext(JSON.parse(raw))
    } catch {
      value = null
    }
    if (value === null || value === undefined) {
      removeSealed(storageKey)
      return null
    }
    await writeSealed(userId, storageKey, value)
    return value
  }

  try {
    const plaintext = await decryptEnvelopeWithCryptoKey({
      envelope: base64ToBytes(raw.slice(SEALED_PREFIX.length)),
      key: await vaultKey(userId),
      aad: aadFor(userId, storageKey),
    })
    return JSON.parse(new TextDecoder().decode(plaintext)) as T
  } catch {
    if (localStorage.getItem(storageKey) === raw) removeSealed(storageKey)
    return null
  }
}

/** Forget every vault key, so nothing sealed on this browser can be opened again. */
export async function deleteVaultKeys(): Promise<void> {
  generation++
  keys = new Map()
  try {
    const db = await openDatabase()
    try {
      await settle(db.transaction(KEY_STORE, 'readwrite').objectStore(KEY_STORE).clear())
    } finally {
      db.close()
    }
  } catch {
    // No IndexedDB: the in-memory keys above were the only copies.
  }
}
