import SwiftUI

/// The bike share station the ride depends on (`DockWatchCard.vue`): its name and count, or a warning when it may run
/// out, with a switch to the nearest other station.
struct DockWatchCard: View {
    let docks: DockWatchStore
    let need: DockNeed

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Image(systemName: "bicycle")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(docks.warning == nil ? Color.secondary : .orange)
                Text(verbatim: docks.warning ?? docks.stationName)
                    .font(docks.warning == nil ? .subheadline : .subheadline.weight(.semibold))
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if docks.warning == nil, let station = docks.station {
                    let n = need == .dock ? station.docks : station.bikes
                    Text(verbatim: t("guidance.docks.\(need == .dock ? "docks" : "bikes")", ["n": n], count: n))
                        .font(.subheadline).foregroundStyle(.secondary).monospacedDigit()
                }
            }
            if docks.warning != nil, let alternative = docks.alternative, !docks.dismissed {
                HStack(spacing: 8) {
                    Button { Task { await docks.accept() } } label: {
                        Text(verbatim: t("guidance.docks.switchTo", ["station": alternative.name]))
                            .font(.subheadline.weight(.semibold)).lineLimit(1).frame(maxWidth: .infinity, minHeight: 32)
                    }
                    .buttonStyle(.glassProminent)
                    .tint(.blue)
                    .disabled(docks.isSwitching)
                    Button(action: docks.dismiss) {
                        Text("guidance.docks.keep").font(.subheadline.weight(.semibold)).padding(.horizontal, 6).frame(minHeight: 32)
                    }
                    .buttonStyle(.glass)
                }
                .buttonBorderShape(.capsule)
            }
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .glassEffect(.regular, in: .rect(cornerRadius: 22))
    }
}

/// Other stations to switch to (`DockPanel.vue`), shortest walk first. Opened because the station ran out, it takes
/// the best after a countdown unless touched.
struct DockPanel: View {
    let docks: DockWatchStore
    let onFound: () -> Void
    let onDone: () -> Void

    @State private var auto = false
    @State private var touched = false
    @State private var picking: String?
    @State private var countdown: OfferCountdown?
    @Environment(\.scenePhase) private var scenePhase

    private let markers = GuidanceResultsStore.shared
    private let settings = GuidanceSettingsStore.shared

    private var need: DockNeed { docks.watched?.need ?? .dock }
    private var best: StationOption? { docks.options.first }
    private var counting: Bool { auto && settings.guidance.autoSwitchDocks && !touched && best != nil && picking == nil }

    var body: some View {
        List {
            if let warning = docks.warning {
                Section {
                    Label { Text(verbatim: warning) } icon: { Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange) }
                        .font(.subheadline.weight(.semibold))
                }
            }
            Section {
                if docks.isLoadingAlternatives && docks.options.isEmpty {
                    HStack { Spacer(); ProgressView(); Spacer() }.frame(minHeight: 88)
                } else {
                    ForEach(docks.options) { option in row(option) }
                }
            }
        }
        .overlay {
            if !docks.isLoadingAlternatives && docks.options.isEmpty {
                ContentUnavailableView(LocalizedStringKey(String("guidance.docks.none.\(need.rawValue)")), systemImage: "bicycle")
            }
        }
        .safeAreaInset(edge: .bottom) {
            if auto, let best { autoPick(best) }
        }
        .contentMargins(.top, 4, for: .scrollContent)
        .simultaneousGesture(DragGesture(minimumDistance: 4).onChanged { _ in touched = true })
        .navigationTitle(LocalizedStringKey(String("guidance.docks.pick.\(need.rawValue)")))
        .navigationBarTitleDisplayMode(.inline)
        .task {
            if docks.pickRequested {
                auto = true
                docks.pickRequested = false
            }
            if docks.options.isEmpty { await docks.loadAlternatives() }
            showMarkers()
            if !docks.options.isEmpty { onFound() }
        }
        .onChange(of: docks.options.map(\.id)) { showMarkers() }
        .onChange(of: counting, initial: true) { _, running in countdown = running ? OfferCountdown(duration: DockWatch.autoPickSeconds) : nil }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { countdown?.resume() } else { countdown?.pause() }
        }
        .task(id: countdown) {
            guard let countdown, !countdown.isPaused else { return }
            try? await Task.sleep(for: .seconds(countdown.remaining()))
            guard !Task.isCancelled, counting, let best else { return }
            pick(best)
        }
        .onChange(of: docks.watched == nil) { _, gone in if gone { onDone() } }
        .onDisappear { markers.clear() }
    }

    private func showMarkers() {
        markers.show(docks.options.map(Self.place)) { id in
            touched = true
            if let option = docks.options.first(where: { $0.id == id }) { pick(option) }
        }
    }

    /// A station as the map draws a result: the bike share glyph in the basemap's bicycle infrastructure colour.
    private static func place(_ option: StationOption) -> Place {
        var place = Place(id: option.id)
        place.name = AttributedValue(value: option.name, sourceId: "gbfs")
        place.geometry = AttributedValue(value: PlaceGeometry(type: .point, center: option.location), sourceId: "gbfs")
        place.icon = PlaceIcon(category: "sport_and_leisure", icon: "bicycle-share", iconPack: "maki")
        return place
    }

    private func row(_ option: StationOption) -> some View {
        Button {
            touched = true
            pick(option)
        } label: {
            HStack(spacing: 12) {
                ItemIcon("bicycle-share", iconPack: .maki, size: .sm, variant: .solid,
                         customColor: CategoryPaletteStore.shared.color("sport_and_leisure", dark: false), shape: .circle)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: option.name).lineLimit(1)
                    Text(verbatim: t("guidance.docks.\(need == .dock ? "docks" : "bikes")", ["n": option.available], count: option.available))
                        .font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer(minLength: 8)
                if picking == option.id {
                    ProgressView()
                } else {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(verbatim: t("guidance.pick.minutes", ["n": max(1, Int((option.walkSeconds / 60).rounded()))]))
                            .font(.body.weight(.semibold)).monospacedDigit()
                        Text("guidance.pick.walk").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .frame(minHeight: 44)
        }
        .tint(.primary)
        .disabled(picking != nil)
    }

    private func autoPick(_ best: StationOption) -> some View {
        Button { pick(best) } label: {
            HStack {
                Text(verbatim: t("guidance.docks.goTo", ["station": best.name])).lineLimit(1)
                if let countdown {
                    SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
                        Text(verbatim: String(Int(countdown.remaining(at: context.date).rounded(.up)))).monospacedDigit().opacity(0.7)
                    }
                }
            }
            .font(.headline)
            .frame(maxWidth: .infinity, minHeight: 44)
        }
        .buttonStyle(.glassProminent)
        .buttonBorderShape(.capsule)
        .tint(.blue)
        .disabled(picking != nil)
        .padding(.horizontal, 20)
        .padding(.bottom, 8)
    }

    private func pick(_ option: StationOption) {
        guard picking == nil else { return }
        picking = option.id
        Task {
            let switched = await docks.pick(option.name, at: option.location)
            picking = nil
            if switched { onDone() } else { BannerStore.shared.error(t("guidance.docks.failed")) }
        }
    }
}
