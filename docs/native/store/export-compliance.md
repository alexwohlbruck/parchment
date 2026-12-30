# Export compliance (encryption)

Draft for Alex to confirm. This is a reading of the rules against what the code does, not legal advice.

## What the apps use

| App | Library | Algorithms | Used for |
|---|---|---|---|
| iOS, iPadOS, Mac, watchOS | CryptoKit and Security (part of Apple's OS) | X25519, Ed25519, AES-GCM, HKDF, SHA-256 | End-to-end encryption of library records, shares and location sharing; signing; the Keychain |
| Android, Wear OS | Tink 1.24 (`tink-android`) and the platform's JCA | X25519, Ed25519, AES-GCM, HKDF | The same, byte-compatible with iOS |
| All | The OS's TLS | HTTPS | Every request |

No proprietary or non-standard algorithms, and no cryptography the iOS app ships in its own binary: every primitive comes from CryptoKit.

## App Store Connect

Answer for every build:

1. **Does your app use encryption?** Yes.
2. **What type of encryption algorithms does your app implement?** *None of the algorithms mentioned above*. The app only uses or accesses the encryption in Apple's operating system (CryptoKit, TLS). Apple treats that as exempt from documentation upload.
3. Result: no export compliance documentation, no French declaration.

Because the answer is the same for every build, `ios/project.yml` now sets `ITSAppUsesNonExemptEncryption` to `false` in the iPhone and watch apps' Info.plist, so TestFlight stops asking per build. Until now every uploaded build was left with the question unanswered (`usesNonExemptEncryption: null`), which keeps it out of external testing.

**If Alex disagrees** (for example, counsel says end-to-end encryption of user data is not covered by "within the OS"), set the key to `true`, answer *Standard encryption algorithms instead of, or in addition to, using the OS*, and:

- the app is mass-market encryption under ECCN 5D992.c; since the March 2021 EAR changes it needs no self-classification report or BIS notification for standard algorithms in publicly available source;
- for France, App Store Connect asks for the French ANSSI declaration (or its receipt) before the app can be sold there.

## Google Play

Play asks no encryption question at upload. The same US rules apply: Tink with standard algorithms is mass-market (5D992.c), publicly available, so nothing is filed. Play Console → App content has no export section to fill.

## Open source note

Parchment's source is public. Under EAR §742.15(b) as amended in 2021, publicly available encryption source that uses only standard cryptography needs no email notification to BIS and the NSA. A notification would only be needed if a non-standard algorithm were ever added.
