import Foundation

/// The Friends layer (`default:friends-locations`) is drawn by 20d's markers, never as a style layer.
extension LayersStore {
    static let friendsTemplateId = "default:friends-locations"

    var isFriendsLayerVisible: Bool {
        #if DEBUG
        if LaunchOptions.friendsFixture { return true }
        #endif
        return library.layers.first { $0.configuration?["id"]?.stringValue == "friends-locations" }?.visible ?? false
    }
}
