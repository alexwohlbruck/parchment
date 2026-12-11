import ParchmentKit
import SwiftUI

/// What a row asks the page to do: the prompts and pickers live on the page.
struct RegionRowActions {
    var rename: (OfflineRegion) -> Void
    var delete: (OfflineRegion) -> Void
    var pickDate: (OfflineRegion) -> Void
    var press: (String?) -> Void
}

/// `RegionRow.vue`: an area's name, its status line and progress, with Pause or Resume, and the More menu.
struct RegionRow: View {
    @Environment(Router.self) private var router
    let region: OfflineRegion
    let actions: RegionRowActions

    private let store = OfflineStore.shared

    var body: some View {
        HStack(spacing: 12) {
            Button {
                router.push(.offlineMapsEdit(id: region.id))
            } label: {
                HStack(spacing: 12) {
                    ItemIcon("Map", color: .cobalt, size: .sm)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: region.name)
                            .font(.body)
                            .foregroundStyle(.primary)
                            .lineLimit(1)
                        Text(verbatim: detail)
                            .font(.subheadline)
                            .foregroundStyle(region.status == .failed ? AnyShapeStyle(.red) : AnyShapeStyle(.secondary))
                            .lineLimit(1)
                            .contentTransition(.numericText())
                        if inProgress {
                            ProgressView(value: Double(store.percent(region)), total: 100)
                                .tint(region.status == .paused ? Color.secondary : Theme.primary)
                                .padding(.top, 3)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .frame(minHeight: 44)
                .contentShape(.rect)
            }
            .buttonStyle(PressReportingStyle(onPress: { actions.press($0 ? region.id : nil) }))
            trailingControl
            Menu {
                RegionMenuItems(region: region, actions: actions)
            } label: {
                Image(systemName: "ellipsis")
                    .frame(width: 32, height: 32)
                    .contentShape(.rect)
            }
            .buttonStyle(.borderless)
            .foregroundStyle(.secondary)
            .accessibilityLabel(Text("general.more"))
        }
        .contextMenu { RegionMenuItems(region: region, actions: actions) }
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button("general.delete", systemImage: "trash", role: .destructive) { actions.delete(region) }
            if region.status != .downloading {
                Button("offlineMaps.actions.update", systemImage: "arrow.clockwise") { Task { await store.update(region.id) } }
                    .tint(.blue)
            }
        }
    }

    private var inProgress: Bool { region.status == .downloading || region.status == .paused }

    @ViewBuilder private var trailingControl: some View {
        switch region.status {
        case .downloading:
            control("offlineMaps.actions.pause", "pause.fill") { store.pause(region.id) }
        case .paused:
            control("offlineMaps.actions.resume", "play.fill") { store.resume(region.id) }
        case .failed:
            control("offlineMaps.actions.resume", "arrow.clockwise") { store.resume(region.id) }
        case .ready:
            EmptyView()
        }
    }

    private func control(_ label: LocalizedStringKey, _ symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.body)
                .frame(width: 32, height: 32)
                .contentShape(.rect)
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(Text(label))
    }

    private var detail: String {
        switch region.status {
        case .downloading: return t("offlineMaps.region.saving", ["percent": store.percent(region)])
        case .paused: return t("offlineMaps.region.paused", ["percent": store.percent(region)])
        case .failed: return t("offlineMaps.region.failed", ["count": region.failed], count: region.failed)
        case .ready:
            let size = FormatBytes.format(Double(region.bytes))
            if let keep = region.keepUntil { return t("offlineMaps.region.keepUntil", ["size": size, "date": KeepUntilLabel.short(keep)]) }
            if let until = region.timetableUntil { return t("offlineMaps.region.readyTransit", ["size": size, "date": KeepUntilLabel.short(until)]) }
            let updated = (try? Date(region.updatedAt, strategy: .iso8601)).map(KeepUntilLabel.short) ?? ""
            return t("offlineMaps.region.ready", ["size": size, "date": updated])
        }
    }
}

/// The More menu, shared by the row's button and its context menu.
struct RegionMenuItems: View {
    @Environment(Router.self) private var router
    let region: OfflineRegion
    let actions: RegionRowActions

    private let store = OfflineStore.shared

    var body: some View {
        Button("offlineMaps.actions.edit", systemImage: "crop") { router.push(.offlineMapsEdit(id: region.id)) }
        Button("offlineMaps.actions.update", systemImage: "arrow.clockwise") { Task { await store.update(region.id) } }
            .disabled(region.status == .downloading)
        Menu {
            KeepUntilMenuItems(selection: region.keepUntil, choose: { store.setKeepUntil(region.id, $0) },
                               pickDate: { actions.pickDate(region) })
        } label: {
            Label("offlineMaps.actions.keep", systemImage: "calendar.badge.clock")
        }
        Button("offlineMaps.actions.rename", systemImage: "pencil") { actions.rename(region) }
        Divider()
        Button("general.delete", systemImage: "trash", role: .destructive) { actions.delete(region) }
    }
}

/// Tells the page while a row is held, so its area darkens on the map.
private struct PressReportingStyle: ButtonStyle {
    let onPress: (Bool) -> Void

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .onChange(of: configuration.isPressed) { _, pressed in onPress(pressed) }
    }
}
