import Foundation

/// The Friends (`default:friends-locations`) and Trackers (`default:trackers-locations`) layers are drawn as live
/// markers, never as style layers.
extension LayersStore {
    static let friendsTemplateId = "default:friends-locations"

    var isFriendsLayerVisible: Bool {
        #if DEBUG
        if LaunchOptions.friendsFixture { return true }
        #endif
        return library.layers.first { $0.configuration?["id"]?.stringValue == "friends-locations" }?.visible ?? false
    }

    var isTrackersLayerVisible: Bool {
        #if DEBUG
        if LaunchOptions.friendsFixture { return true }
        #endif
        return library.layers.first { $0.configuration?["id"]?.stringValue == "trackers-locations" }?.visible ?? false
    }
}
