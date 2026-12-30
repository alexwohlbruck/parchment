import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

/// The web's vectors, loaded once. The file is a straight copy of `web/src/test/fixtures/identity/vectors.json`.
nonisolated enum IdentityVectors {
    private final class BundleMarker {}

    static let ordered: [OrderedJSON] = {
        let url = Bundle(for: BundleMarker.self).url(forResource: "vectors", withExtension: "json")!
        return OrderedJSON.parse(try! Data(contentsOf: url))["vectors"]!.arrayValue!
    }()

    static let all: [JSONValue] = ordered.map(\.plain)

    static func of(kind: String) -> [JSONValue] {
        all.filter { $0["kind"]?.stringValue == kind }
    }
}

struct CryptoEnvelopeTests {
    @Test func encodesTheAADAsTheWebDoes() throws {
        for vector in IdentityVectors.of(kind: "aad-encoding") {
            let aad = try #require(vector["input"]?["aad"]?.decode(AADFields.self))
            #expect(try aad.aad.encoded().hex == vector["expected"]?["bytes"]?.stringValue)
        }
    }

    @Test func sealsAndOpensTheV2Envelope() throws {
        for vector in IdentityVectors.of(kind: "envelope-v2") {
            let input = try #require(vector["input"])
            let key = Data(hex: input["key"]!.stringValue!)
            let aad = try #require(input["aad"]?.decode(AADFields.self)).aad
            let random = QueuedRandom(input["random"]!.arrayValue!.map { $0.stringValue! })
            let envelope = try CryptoEnvelope.sealString(input["plaintext"]!.stringValue!, key: key, aad: aad, random: random)
            #expect(envelope == vector["expected"]?["envelope"]?.stringValue)
            #expect(try CryptoEnvelope.openString(envelope, key: key, aad: aad) == vector["expected"]?["opened"]?.stringValue)
        }
    }

    @Test func rejectsMalformedEnvelopesBeforeDecrypting() {
        let key = Data(repeating: 1, count: 32)
        let aad = AAD(userId: "", recordType: "", recordId: "", keyContext: "")
        #expect(throws: EnvelopeError.tooShort) { try CryptoEnvelope.open(Data(count: 29), key: key, aad: aad) }
        #expect(throws: EnvelopeError.unsupportedVersion(1)) { try CryptoEnvelope.open(Data([1, 1]) + Data(count: 28), key: key, aad: aad) }
        #expect(throws: EnvelopeError.unsupportedAlgorithm(2)) { try CryptoEnvelope.open(Data([2, 2]) + Data(count: 28), key: key, aad: aad) }
    }

    @Test func refusesAnOverlongAADField() {
        let aad = AAD(userId: String(repeating: "a", count: 65_536), recordType: "", recordId: "", keyContext: "")
        #expect(throws: EnvelopeError.fieldTooLong) { try aad.encoded() }
    }
}

nonisolated struct AADFields: Decodable {
    var userId: String, recordType: String, recordId: String, keyContext: String
    var aad: AAD { AAD(userId: userId, recordType: recordType, recordId: recordId, keyContext: keyContext) }
}

struct LocalVaultTests {
    private let plaintext = Data("Fixture Bakery".utf8)

    @Test func roundTripsAndBindsTheRecordAndAccount() throws {
        let secure = MemorySecureStore()
        let vault = LocalVault.open(accountId: "acct-a", secure: secure)
        let sealed = try vault.seal(plaintext, recordId: "sealed:blob:recent-places")
        #expect(try vault.open(sealed, recordId: "sealed:blob:recent-places") == plaintext)
        #expect(throws: (any Error).self) { try vault.open(sealed, recordId: "mutations:1") }

        let sameKeyOtherAccount = LocalVault(accountId: "acct-b", key: secure.data(.vault, account: "acct-a")!)
        #expect(throws: (any Error).self) { try sameKeyOtherAccount.open(sealed, recordId: "sealed:blob:recent-places") }

        var flipped = sealed
        flipped[flipped.count - 1] ^= 0x01
        #expect(throws: (any Error).self) { try vault.open(flipped, recordId: "sealed:blob:recent-places") }
    }

    @Test func keepsItsKeyAndANewKeyCantOpenOldEnvelopes() throws {
        let secure = MemorySecureStore()
        let sealed = try LocalVault.open(accountId: "acct", secure: secure).seal(plaintext, recordId: "r")
        #expect(try LocalVault.open(accountId: "acct", secure: secure).open(sealed, recordId: "r") == plaintext)

        LocalVault.deleteKey(accountId: "acct", secure: secure)
        #expect(throws: (any Error).self) { try LocalVault.open(accountId: "acct", secure: secure).open(sealed, recordId: "r") }
    }

    @Test func aSealedValueThatWontOpenIsDeleted() async throws {
        let secure = MemorySecureStore()
        let database = try AccountDatabase.open(at: temporaryPaths().accountDatabase("v"))
        let sealed = SealedValues(database: database, vault: LocalVault.open(accountId: "v", secure: secure))
        try await sealed.save("blob:recent-places", plaintext)
        #expect(try await sealed.load("blob:recent-places") == plaintext)

        let text = try await database.pool.read { db in try Data.fetchOne(db, sql: "SELECT envelope FROM sealed") }
        #expect(text.map { String(decoding: $0, as: UTF8.self).contains("Fixture Bakery") } == false)

        LocalVault.deleteKey(accountId: "v", secure: secure)
        let rekeyed = SealedValues(database: database, vault: LocalVault.open(accountId: "v", secure: secure))
        #expect(try await rekeyed.load("blob:recent-places") == nil)
        #expect(try await database.pool.read { try Int.fetchOne($0, sql: "SELECT COUNT(*) FROM sealed") } == 0)
    }
}
