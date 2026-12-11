#if DEBUG
import Foundation
import ParchmentKit

/// Three friends in Philadelphia, two invitations and one share, for Lookout's screenshots. Debug only; no request is
/// made and nothing here is real.
enum FriendsFixture {
    /// Fills the stores at launch, signed in or not.
    static func install() {
        FriendsStore.shared.applyFixture()
        FriendKeyPinsStore.shared.installFixture()
        FriendLocationsStore.shared.installFixture()
        LocationSharingStore.shared.installFixture()
        VehiclesStore.shared.installFixture()
        DevicesStore.shared.installFixture()
    }

    static let friends: [Friendship] = [
        Friendship(id: "f1", friendHandle: "maya@parchment.example", friendSigningKey: "fixture-signing-maya",
                   friendEncryptionKey: "fixture-encryption-maya", friendName: "Maya Chen"),
        Friendship(id: "f2", friendHandle: "jonah@trailhead.social", friendSigningKey: "fixture-signing-jonah",
                   friendEncryptionKey: "fixture-encryption-jonah", friendName: "Jonah Reyes"),
        Friendship(id: "f3", friendHandle: "priya@parchment.example", friendSigningKey: "fixture-signing-priya",
                   friendEncryptionKey: "fixture-encryption-priya", friendName: "Priya Patel", locationOnRequest: true),
    ]

    static let incoming = [FriendInvitation(id: "i1", fromHandle: "sam_okafor@parchment.example", toHandle: "me@parchment.example",
                                            direction: .incoming)]
    static let outgoing = [FriendInvitation(id: "i2", fromHandle: "me@parchment.example", toHandle: "lee@northwind.example",
                                            direction: .outgoing)]

    static let resolved = RemoteUserInfo(handle: "sam_okafor@parchment.example", signingKey: "s", encryptionKey: "e")

    static func locations(now: Date) -> [String: FriendLocationsStore.Entry] {
        let maya = LocationData(lat: 39.9496, lng: -75.1718, accuracy: 8, altitude: 14, heading: 92, speed: 1.4,
                                timestamp: (now.addingTimeInterval(-90).timeIntervalSince1970 * 1000).rounded(), battery: 0.72,
                                batteryCharging: false)
        let jonah = LocationData(lat: 39.9656, lng: -75.1810, accuracy: 35,
                                 timestamp: (now.addingTimeInterval(-42 * 60).timeIntervalSince1970 * 1000).rounded(), battery: 0.18)
        let priya = LocationData(lat: 39.9440, lng: -75.1500, accuracy: 15, speed: 0,
                                 timestamp: (now.addingTimeInterval(-20).timeIntervalSince1970 * 1000).rounded(), battery: 0.64)
        return [
            "priya@parchment.example": .init(friendHandle: "priya@parchment.example", friendName: "Priya Patel", location: priya,
                                             updatedAt: now.addingTimeInterval(-20)),
            "maya@parchment.example": .init(friendHandle: "maya@parchment.example", friendName: "Maya Chen", location: maya,
                                            updatedAt: now.addingTimeInterval(-90)),
            "jonah@trailhead.social": .init(friendHandle: "jonah@trailhead.social", friendName: "Jonah Reyes", location: jonah,
                                            updatedAt: now.addingTimeInterval(-42 * 60)),
        ]
    }

    static func configs(now: Date) -> [LocationShareService.Config] {
        [.init(friendHandle: "maya@parchment.example", enabled: true, expiresAt: ISODate.format(now.addingTimeInterval(3600))),
         .init(friendHandle: "priya@parchment.example", enabled: true, expiresAt: nil)]
    }
}
#endif
