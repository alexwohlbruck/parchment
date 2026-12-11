import Foundation
import Observation
import ParchmentKit

/// The open place's widgets and their data, as `useWidgets.ts`: static ones decoded at once, async ones fetched
/// in parallel. A widget that fails doesn't show.
@Observable
final class PlaceWidgetsModel {
    enum Content: Equatable {
        case related(RelatedPlacesData)
        case osmTags([OsmTag])
        case bikeshare(BikeshareStatus)
        case transit(TransitStopInfo)
    }

    struct OsmTag: Equatable {
        var key: String
        var value: String
    }

    enum State: Equatable {
        case loading(estimatedHeight: Double)
        case loaded(Content)
        case hidden
    }

    struct Widget: Identifiable, Equatable {
        /// `WidgetDescriptors.key`.
        var id: String
        var descriptor: WidgetDescriptor
        var state: State
        /// A board read from a saved area's timetable with no connection (21d).
        var offline = false
    }

    private(set) var widgets: [Widget] = []
    /// The place and query the widgets were loaded for, so coming back to a place doesn't fetch them again.
    @ObservationIgnored private var loadedFor: Request?

    struct Request: Equatable {
        var placeId: String
        var descriptors: [WidgetDescriptor]
        var complex: Bool
    }

    /// Loads a place's widgets. Cancelling the calling task drops the requests, as a new place does on the web.
    func load(_ request: Request) async {
        guard request != loadedFor else { return }
        loadedFor = nil
        let descriptors = request.descriptors.filter { $0.widgetType.map(WidgetDescriptors.supported.contains) ?? false }
        widgets = descriptors.map { descriptor in
            Widget(id: WidgetDescriptors.key(descriptor), descriptor: descriptor, state: Self.initialState(descriptor))
        }
        let extra = request.complex ? ["complex": "1"] : [:]
        await withTaskGroup(of: (String, State, Bool).self) { group in
            for widget in widgets where widget.descriptor.dataType == .async {
                let descriptor = widget.descriptor
                group.addTask {
                    if let board = await Self.offlineBoard(descriptor) { return (widget.id, .loaded(.transit(board)), true) }
                    return (widget.id, await Self.fetch(descriptor, extra: extra), false)
                }
            }
            for await (id, state, offline) in group where !Task.isCancelled {
                if let index = widgets.firstIndex(where: { $0.id == id }) {
                    widgets[index].state = state
                    widgets[index].offline = offline
                }
            }
        }
        if !Task.isCancelled { loadedFor = request }
    }

    private static func initialState(_ descriptor: WidgetDescriptor) -> State {
        guard descriptor.dataType == .static else { return .loading(estimatedHeight: descriptor.estimatedHeight) }
        guard let data = WidgetDescriptors.staticData(descriptor), let content = decode(descriptor.widgetType, data) else { return .hidden }
        return .loaded(content)
    }

    static func decode(_ type: WidgetType?, _ data: Data) -> Content? {
        let decoder = JSONDecoder()
        switch type {
        case .relatedPlaces:
            return (try? decoder.decode(WidgetResponse<RelatedPlacesData>.self, from: data)).map { .related($0.data.value) }
        case .bikeshare:
            return (try? decoder.decode(WidgetResponse<BikeshareStatus>.self, from: data)).map { .bikeshare($0.data.value) }
        case .osmTags:
            return WidgetDescriptors.osmTags(data).map { .osmTags($0.map { OsmTag(key: $0.key, value: $0.value) }) }
        case .transit:
            return (try? decoder.decode(WidgetResponse<TransitStopInfo>.self, from: data)).map { .transit($0.data.value) }
        case nil:
            return nil
        }
    }

    /// Refetches the async widgets of the loaded place in place, keeping what shows until each answers (a board coming
    /// back from the background).
    func refresh(_ type: WidgetType) async {
        guard let request = loadedFor else { return }
        let extra = request.complex ? ["complex": "1"] : [:]
        for widget in widgets where widget.descriptor.widgetType == type && widget.descriptor.dataType == .async {
            let state = await Self.fetch(widget.descriptor, extra: extra)
            guard !Task.isCancelled, case .loaded = state, let index = widgets.firstIndex(where: { $0.id == widget.id }) else { continue }
            widgets[index].state = state
        }
    }

    /// `offlineWidget`: with no connection, a stop's scheduled departures from a saved timetable.
    private static func offlineBoard(_ descriptor: WidgetDescriptor) async -> TransitStopInfo? {
        guard descriptor.widgetType == .transit, ConnectivityStore.shared.isOffline, OfflineEngine.hasRegions else { return nil }
        let p = descriptor.params
        let query = OfflineStopBoard.Query(feedId: p["feedId"]?.stringValue, stopId: p["stopId"]?.stringValue,
                                           lat: p["lat"]?.numberValue, lng: p["lng"]?.numberValue)
        return await OfflineEngine.shared.departures(query)
    }

    private static func fetch(_ descriptor: WidgetDescriptor, extra: [String: String]) async -> State {
        let params = descriptor.query.merging(extra) { $1 }
        guard let data = try? await PlaceWidgetsService.fetchData(descriptor.type, params: params),
              let content = decode(descriptor.widgetType, data)
        else { return .hidden }
        return .loaded(content)
    }
}
