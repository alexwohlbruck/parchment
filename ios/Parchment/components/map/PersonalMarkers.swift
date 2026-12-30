import Foundation

/// Your devices and trackers stay off the map while guidance or a collection has it.
@MainActor
enum PersonalMarkers {
    static var areHidden: Bool {
        GuidanceStore.shared.isActive || CollectionsStore.shared.openCollectionId != nil
    }
}
