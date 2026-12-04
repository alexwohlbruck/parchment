# Encoding rules

The exact byte-level rules every client must follow to produce data the
others can read and verify. The web client is the reference. Its
known-answer vectors are in `web/src/test/fixtures/identity/vectors.json`,
and a native port should pass every one of them.

## Canonical JSON

Everything Parchment signs or hashes as JSON uses
[RFC 8785](https://www.rfc-editor.org/rfc/rfc8785) (JCS):

- Object keys sorted by UTF-16 code units, recursively. Array order is kept.
- No whitespace.
- Numbers serialized as ECMAScript does (`0.1`, `1e+21`, `1.5e-7`, `-0` → `0`).
- Strings escaped as `JSON.stringify` does.

Inputs where JavaScript and JCS would disagree are rejected, not
serialized:

- **Integer-like keys** (`^(0|[1-9][0-9]*)$`). JavaScript objects list them
  first in numeric order.
- **Non-finite numbers** (`NaN`, `Infinity`).
- **Lone surrogates** in keys or strings.

In JavaScript, a member whose value is `undefined` is left out, the same as a
missing key.

Implementation: `canonicalJson` in `server/src/lib/federation/canonical-json.ts`,
shared with the web client. It covers the v2 federation signature
(`buildClientSignableV2`), the server-to-server wrapper, and the inbox body
hash. Swift and Kotlin can use any JCS library.

Note that Swift's `String <` compares by Unicode canonical equivalence, not
by UTF-16 code units. Sort keys with `a.utf16.lexicographicallyPrecedes(b.utf16)`.
Kotlin's `String.compareTo` already compares UTF-16 code units.

## v1 signable string

Client-local signatures use an older form: the device-transfer sender
signature (`type` `device-transfer`) and passkey slot signatures (`type`
`wrapped-km-slot`):

```
{"type":<JSON string>,<canonical payload members>}
```

The rest is the payload's canonical JSON with its outer braces removed. A
payload key named `type` is rejected. Stored slot signatures are re-verified,
so this form cannot change.

## Handles in friend shares

Aliases are `[A-Za-z0-9_]{3,30}`, domains are ASCII hostnames, and the
server looks aliases up case-insensitively. Each side may store the other's
handle in a different case, so friend shares lowercase every handle (ASCII
only) before using it:

- **Relationship id:** lowercase both handles, sort them by code unit, and
  join them with `::`. For example, `alice@a.example::bob@b.example`.
- **AAD:** `userId` is the lowercased recipient handle, `recordId` is the
  relationship id, and `keyContext` is
  `parchment-ecies-v1|from=<sender>|to=<recipient>|ts=<timestamp>`, with both
  handles lowercased.

## Device-transfer SAS

The HKDF input is the two ephemeral public keys, sorted by bytes, followed by
the UTF-8 bytes of the session id. The buffer is sized by byte length, so
non-ASCII session ids work.

## Base64

Parchment always produces RFC 4648 standard-alphabet base64 with padding
(`btoa`). The web decoder (`atob`) is lenient: it accepts missing padding,
ASCII whitespace, and non-zero trailing bits. Every value Parchment produces
is padded and canonical, so a strict decoder reads all of them.

- Swift `Data(base64Encoded:)` requires padding.
- Java `Base64.getDecoder()` makes padding optional and rejects whitespace.

Don't compare base64 strings to test whether two values are equal. Decode
them and compare the bytes.

## Key contexts

Per-record keys come from HKDF info strings built from record ids:

- `parchment-collection-<id>` (key version 1)
- `parchment-collection-<id>-v<n>`
- `parchment-collection-<kind>:<id>` for sealed records, where `<kind>` is
  `canvas`, `canvas-body`, `route`, `route-body`, `trip` or `trip-body`

Two ids could in principle produce the same string, for example a collection
id ending in `-v2` or starting with `canvas:`. The AAD binds the record id with a length prefix, so a
collision would reuse a key but could not open the other record. Ids are
server-generated. A client must never let a user choose one.
