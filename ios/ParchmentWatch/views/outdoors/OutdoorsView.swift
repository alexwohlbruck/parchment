import ParchmentKit
import SwiftUI

/// Outdoors (31n): mark where you stand, record and retrace your path, and the marked locations with which way each is.
struct OutdoorsView: View {
    @State private var backtrack = BacktrackStore.shared
    @State private var marked = MarkedLocationsStore.shared
    @State private var location = LiveLocationService.shared
    @State private var altimeter = AltimeterStore.shared
    @State private var contexts = WatchContextStore.shared

    var body: some View {
        List {
            Section {
                Button(action: markHere) {
                    Label(t("watch.map.markLocation"), systemImage: "flag")
                }
                .disabled(location.fix == nil)
                if backtrack.isRecording {
                    Button(action: backtrack.stop) {
                        Label(t("watch.backtrack.stop"), systemImage: "stop.circle")
                    }
                } else {
                    Button(action: backtrack.start) {
                        Label(t("watch.backtrack.start"), systemImage: "record.circle")
                    }
                }
                if backtrack.canRetrace {
                    Button(action: backtrack.retrace) {
                        Label(t("watch.backtrack.retrace"), systemImage: "arrow.uturn.backward")
                    }
                    .disabled(WatchGuidanceSession.shared.isActive)
                }
            }
            if !marked.locations.isEmpty {
                Section(t("watch.map.markedLocations")) {
                    ForEach(marked.locations.reversed()) { mark in
                        NavigationLink(value: WatchPage.marked(mark.id)) { MarkedRow(mark: mark, fix: location.fix, heading: location.heading, units: units) }
                    }
                }
            }
        }
        .navigationTitle(t("watch.home.outdoors"))
        .onAppear {
            location.start()
            altimeter.startElevation()
        }
        .onDisappear {
            location.stop()
            altimeter.stopElevation()
        }
        #if DEBUG
        .task { await LaunchFixture.driveOutdoors(markHere: markHere) }
        #endif
    }

    private var units: UnitSystem { contexts.context?.settings.units ?? .device() }

    private func markHere() {
        if let mark = marked.markHere() { WatchRouter.shared.path.append(.marked(mark.id)) }
    }
}

/// A marked location: when it was marked, then how far and which way (E9).
private struct MarkedRow: View {
    let mark: MarkedLocation
    let fix: LiveLocationService.Fix?
    let heading: Double?
    let units: UnitSystem

    var body: some View {
        VStack(alignment: .leading) {
            Text(Date(timeIntervalSince1970: Double(mark.createdAt) / 1000), format: .dateTime.month().day().hour().minute())
            if let fix {
                Label {
                    Text(verbatim: DistanceFormat.format(meters: fix.coordinates.meters(to: mark.coordinates), units: units))
                } icon: {
                    Image(systemName: "location.north.fill")
                        .rotationEffect(.degrees(Geodesy.bearingDeg(fix.coordinates, mark.coordinates) - (heading ?? 0)))
                }
                .font(.footnote)
                .foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
