import Foundation
import Observation

/// The time every temporal layer draws. Session only: a fixed time restored on launch would quietly show last
/// Tuesday's map.
@Observable
final class MapTimeStore {
    static let shared = MapTimeStore()

    /// The acts masks and the terminator move slower than this.
    static let tick: Duration = .seconds(60)

    private(set) var isLive = true
    /// Also anchors a fixed time's week.
    private(set) var now = Date.now
    /// The clock's hour while live, which the network's filters read so they change only on the hour.
    private(set) var liveHour = ServiceHour(date: .now)
    private var fixedDay = 0
    private var fixedMinutes = 0
    /// From the style export's `controls.json`.
    var temporalLayers: [TemporalLayer]

    @ObservationIgnored private let layers: LayersStore
    @ObservationIgnored private let appearances: LayerAppearanceStore

    init(
        layers: LayersStore = .shared,
        appearances: LayerAppearanceStore = .shared,
        temporalLayers: [TemporalLayer]? = nil
    ) {
        self.layers = layers
        self.appearances = appearances
        self.temporalLayers = temporalLayers ?? BasemapStyleService.shared.temporalLayers()
        #if DEBUG
        if let fixed = LaunchOptions.mapTime { setFixedTime(day: fixed.day, minutes: fixed.minutes) }
        #endif
    }

    var activeLayerIds: [String] {
        TemporalLayers.activeIds(
            temporalLayers,
            isVisible: layers.isVisible(groupId:),
            appearanceOf: { self.appearances.appearance(of: $0)?.id }
        )
    }

    var isActive: Bool { !activeLayerIds.isEmpty }

    var time: Date {
        isLive ? now : MapTime.dateAtDaySlot(fixedDay, minutes: fixedMinutes, from: now)
    }

    var serviceHour: ServiceHour { isLive ? liveHour : ServiceHour(date: time) }

    var displayDay: Int { MapTime.weekdayIndex(time) }
    var displayMinutes: Int { MapTime.minutesOfDay(time) }

    func setFixedTime(day: Int, minutes: Int) {
        fixedDay = day
        fixedMinutes = minutes
        isLive = false
    }

    func goLive() {
        now = .now
        liveHour = ServiceHour(date: now)
        isLive = true
    }

    /// Follows the clock while live: `now` every minute only `byMinute` (the terminator), else on the hour.
    func advance(byMinute: Bool, at date: Date = .now) {
        guard isLive else { return }
        let hour = ServiceHour(date: date)
        if hour != liveHour { liveHour = hour }
        if byMinute || hour != ServiceHour(date: now) { now = date }
    }
}
