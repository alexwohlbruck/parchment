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

/// OSM Notes (`default:osm-notes`) are drawn as markers fetched per viewport, never as style layers.
extension LayersStore {
    var isNotesLayerVisible: Bool {
        #if DEBUG
        if LaunchOptions.osmFixture { return true }
        #endif
        return library.layers.first { $0.configuration?["id"]?.stringValue == "osm-notes" }?.visible ?? false
    }
}
