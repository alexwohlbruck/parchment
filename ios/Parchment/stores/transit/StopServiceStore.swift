import Observation

/// What the open departure boards say runs at each stop (`setStopService`), so the map's bullets fade where the page's
/// do. Each publisher keeps its own entry, so a line page and a station page can both answer.
@Observable
final class StopServiceStore {
    enum Source: Hashable {
        /// A place page's board, by the place's id.
        case place(String)
        /// A line page, by its `feedId/routeId`, so a page pushed over another keeps its own answer.
        case route(String)
    }

    static let shared = StopServiceStore()

    private var bySource: [Source: StationSymbols.StopService] = [:]

    /// Routes running per bare stop id, merged across publishers; nil when no board has answered.
    var merged: StationSymbols.StopService? { StationSymbols.merge(bySource.values) }

    /// Publishes a board's answer; nil or empty withdraws it.
    func publish(_ source: Source, _ running: StationSymbols.StopService?) {
        let next = running?.isEmpty == false ? running : nil
        if bySource[source] != next { bySource[source] = next }
    }
}
