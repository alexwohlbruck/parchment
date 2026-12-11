import Foundation
import ParchmentKit
import WidgetKit

/// Notes each trip guidance starts in the widgets' `TripMemory`: the mode to its destination, as Directions selects it,
/// and the lines it rides.
enum TripMemoryService {
    static func record(_ trip: TripOption, segments: [TimelineSegment], at now: Date = .now) {
        guard let end = segments.last?.geometry.last else { return }
        let lines = segments.compactMap(watchedLine)
        let mode = trip.mode == "cycling" ? SelectedMode.biking : trip.mode
        TripMemoryFile.update { $0.record(destination: end, mode: mode, lines: lines, at: now) }
        WidgetCenter.shared.reloadAllTimelines()
    }

    /// The line a transit segment rides, in the colours the trip card draws it.
    static func watchedLine(_ segment: TimelineSegment) -> WatchedLine? {
        guard let id = segment.transitDetails?["route"]?["id"]?.stringValue else { return nil }
        let (feedId, routeId) = TransitAlerts.splitFeedId(id)
        return WatchedLine(feedId: feedId.nilIfEmpty, routeId: routeId, name: segment.lineLongName?.nilIfEmpty ?? "",
                           bullet: LineBullet(label: segment.lineName ?? "", color: segment.lineColor, textColor: segment.lineTextColor,
                                              shape: segment.lineShape))
    }
}
