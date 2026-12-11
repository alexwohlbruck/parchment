import Observation

/// Whether the About sheet is showing; the map's attribution button and the account menu open it.
@Observable
final class AboutStore {
    static let shared = AboutStore()

    var isOpen = false
}
