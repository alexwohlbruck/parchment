import AppIntents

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
