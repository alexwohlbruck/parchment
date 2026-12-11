package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.friends.LocationData
import app.parchment.lib.time.isoString
import app.parchment.stores.friends.FriendPosition
import app.parchment.stores.friends.PinRecord
import app.parchment.stores.friends.PinStatus
import app.parchment.types.Coordinates
import app.parchment.types.FriendInvitation
import app.parchment.types.Friendship
import app.parchment.types.ShareConfig
import app.parchment.types.UserVehicle

/** `--ez friends-fixture true`: friends, invitations, positions, shares, pins and vehicles around Philadelphia, without a server. */
object FriendsFixture {
    private const val MINUTE = 60_000L

    fun install(container: AppContainer, now: Long = System.currentTimeMillis(), devices: String? = null) {
        val friends = listOf(
            Friendship("f1", friendHandle = "maya@parchment.app", friendSigningKey = "c2lnbmluZy1tYXlh", friendEncryptionKey = "ZW5jcnlwdC1tYXlh", friendName = "Maya Chen"),
            Friendship("f2", friendHandle = "jonas@parchment.app", friendSigningKey = "c2lnbmluZy1qb25hcw", friendEncryptionKey = "ZW5jcnlwdC1qb25hcw", friendName = "Jonas Weber"),
            Friendship("f3", friendHandle = "priya@other.example", friendSigningKey = "c2lnbmluZy1wcml5YQ", friendEncryptionKey = "ZW5jcnlwdC1wcml5YQ"),
            Friendship("f4", friendHandle = "rosa@parchment.app", friendSigningKey = "c2lnbmluZy1yb3Nh", friendEncryptionKey = "ZW5jcnlwdC1yb3Nh", friendName = "Rosa Alvarez", locationOnRequest = true),
        )
        val invitations = listOf(
            FriendInvitation("i1", fromHandle = "sam@parchment.app", toHandle = "me@parchment.app", direction = FriendInvitation.INCOMING),
            FriendInvitation("i2", fromHandle = "me@parchment.app", toHandle = "lee@other.example", direction = FriendInvitation.OUTGOING),
        )
        container.friendsFixture = true
        container.friendKeyPinsStore.fixture = mapOf(
            "maya@parchment.app" to PinRecord("c2lnbmluZy1tYXlh|ZW5jcnlwdC1tYXlh", PinStatus.Match, verified = true),
            "jonas@parchment.app" to PinRecord("c2lnbmluZy1qb25hcw|ZW5jcnlwdC1qb25hcw", PinStatus.Mismatch, verified = false),
        )
        container.friendsStore.fixture = friends to invitations
        container.friendLocationsStore.fixture = mapOf(
            "maya@parchment.app" to FriendPosition(
                "maya@parchment.app", "Maya Chen", null,
                LocationData(39.9526, -75.1652, accuracy = 8.0, altitude = 12.0, heading = 90.0, speed = 1.4, timestamp = (now - 2 * MINUTE).toDouble(), battery = 0.82, batteryCharging = false),
                now - 2 * MINUTE,
            ),
            "rosa@parchment.app" to FriendPosition(
                "rosa@parchment.app", "Rosa Alvarez", null,
                LocationData(39.9440, -75.1500, accuracy = 15.0, speed = 0.0, timestamp = (now - 20_000).toDouble(), battery = 0.64),
                now - 20_000,
            ),
            "jonas@parchment.app" to FriendPosition(
                "jonas@parchment.app", "Jonas Weber", null,
                LocationData(39.9496, -75.1503, accuracy = 40.0, timestamp = (now - 25 * MINUTE).toDouble(), battery = 0.18, batteryCharging = true),
                now - 25 * MINUTE,
            ),
        )
        container.devicesStore.fixture = DevicesFixture.devices(container.deviceIdStore.current ?: "fixture-this", now, devices)
        container.locationSharingStore.fixture = listOf(ShareConfig("maya@parchment.app", true, isoString(now + 60 * MINUTE)))
        container.vehiclesStore.fixture = listOf(
            UserVehicle("v1", "car", "electric", "Blue Civic", isActive = true, lastKnownLocation = Coordinates(39.9550, -75.1590), locationSource = "manual", locationUpdatedAt = isoString(now - 40 * MINUTE)),
            UserVehicle("v2", "bike", null, null, isActive = true, lastKnownLocation = null),
        )
    }
}
