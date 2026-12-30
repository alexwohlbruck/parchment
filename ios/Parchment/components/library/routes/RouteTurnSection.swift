import ParchmentKit
import SwiftUI

/// `RouteCueSheet.vue` as a list section: the turns, collapsed, each showing its spot on the map when tapped.
struct RouteTurnSection: View {
    let geometry: [[Double]]
    let segments: [JSONValue]

    @State private var expanded = false
    private let store = RouteInsightsStore.shared

    var body: some View {
        let cues = RouteTrack.routeCues(segments, RouteTrack.cumulativeDistances(geometry))
        if !cues.isEmpty {
            Section {
                DisclosureGroup(isExpanded: $expanded) {
                    // String ids, so the host list's climb selection never picks a turn.
                    ForEach(Array(cues.enumerated()), id: \.offset.description) { index, cue in
                        row(cue, since: index > 0 ? cue.startDistance - cues[index - 1].startDistance : nil)
                    }
                } label: {
                    LabeledContent {
                        Text(verbatim: "\(cues.count)")
                    } label: {
                        Text("library.routeInsights.turns")
                    }
                }
            }
            .onChange(of: geometry) { store.pinned = nil }
        }
    }

    private func row(_ cue: RouteTrack.Cue, since: Double?) -> some View {
        Button {
            store.pinned = cue.coordinate
            MapStore.shared.fit([Coordinates(lat: cue.coordinate[1], lng: cue.coordinate[0])], maxZoom: 17)
        } label: {
            LabeledContent {
                VStack(alignment: .trailing, spacing: 0) {
                    if let since { Text(verbatim: DistanceFormat.format(meters: since, units: AppStore.shared.unitSystem)) }
                    Text(verbatim: DistanceFormat.format(meters: cue.startDistance, units: AppStore.shared.unitSystem))
                        .font(.caption).foregroundStyle(.secondary)
                }
                .monospacedDigit()
            } label: {
                Label {
                    Text(verbatim: cue.text)
                } icon: {
                    ManeuverIconView(kind: ManeuverKind(type: cue.type, modifier: cue.modifier), exit: cue.exitNumber, size: 20)
                }
            }
        }
        .tint(.primary)
    }
}
