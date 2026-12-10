import AppIntents
import Foundation

public struct DeparturesWidgetConfiguration: WidgetConfigurationIntent {
    public static let title: LocalizedStringResource = "platform.widget.departures.title"
    public static let description = IntentDescription("platform.widget.departures.description")

    @Parameter(title: "platform.widget.chooseStop")
    public var stop: StopEntity?

    public init() {}
}

public struct TripTimeWidgetConfiguration: WidgetConfigurationIntent {
    public static let title: LocalizedStringResource = "platform.widget.tripTime.title"
    public static let description = IntentDescription("platform.widget.tripTime.description")

    @Parameter(title: "platform.widget.choosePlace")
    public var place: FrequentEntity?

    public init() {}
}

/// A widget's Refresh: running it is enough, as WidgetKit reloads the widget after a button's intent.
public struct RefreshWidgetIntent: AppIntent {
    public static let title: LocalizedStringResource = "platform.widget.refresh"
    public static let isDiscoverable = false

    public init() {}

    public func perform() async throws -> some IntentResult { .result() }
}

/// Which of a widget's candidates it shows: Leave by's destinations, Want to go's places. Kept in the App Group, and
/// forgotten after an hour so the widget goes back to its best guess.
public nonisolated enum WidgetCycle {
    private static let forgetAfter: TimeInterval = 3600
    private static var defaults: UserDefaults? { UserDefaults(suiteName: AppGroup.id) }

    public static func offset(_ widget: String, now: Date = .now) -> Int {
        guard let defaults, let at = defaults.object(forKey: "cycle-at-\(widget)") as? Date, now.timeIntervalSince(at) < forgetAfter else { return 0 }
        return defaults.integer(forKey: "cycle-\(widget)")
    }

    public static func advance(_ widget: String, now: Date = .now) {
        defaults?.set(offset(widget, now: now) + 1, forKey: "cycle-\(widget)")
        defaults?.set(now, forKey: "cycle-at-\(widget)")
    }

    public static func pick<T>(_ items: [T], widget: String, now: Date = .now) -> T? {
        items.isEmpty ? nil : items[offset(widget, now: now) % items.count]
    }
}

/// A widget's Next: shows its next candidate.
public struct NextWidgetItemIntent: AppIntent {
    public static let title: LocalizedStringResource = "platform.widget.next"
    public static let isDiscoverable = false

    @Parameter(title: "platform.widget.next")
    public var widget: String

    public init() {}

    public init(widget: String) {
        self.widget = widget
    }

    public func perform() async throws -> some IntentResult {
        WidgetCycle.advance(widget)
        return .result()
    }
}
