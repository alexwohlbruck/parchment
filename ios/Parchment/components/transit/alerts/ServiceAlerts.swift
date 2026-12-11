import ParchmentKit
import SwiftUI

/// `ServiceAlerts.vue`: what's disrupted now as tinted rows, notices in a line each, and scheduled work folded behind
/// one quiet toggle. One alert is open at a time. Nothing shows when there are no alerts.
struct ServiceAlerts: View {
    let inEffect: [ServiceAlert]
    let upcoming: [ServiceAlert]
    let now: Date
    var title: LocalizedStringKey?

    @State private var openId: String?
    @State private var showsAllNotices = false
    @State private var showsScheduled = false

    private static let noticesShown = 3

    var body: some View {
        let disruptions = inEffect.filter { TransitAlerts.tone($0) != .info }
        let notices = inEffect.filter { TransitAlerts.tone($0) == .info }
        if !inEffect.isEmpty || !upcoming.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                if let title { SectionHeader(title: title, size: .sm) }
                ForEach(disruptions) { alert in
                    VStack(alignment: .leading, spacing: 6) {
                        DisruptionRow(alert: alert, when: TransitAlerts.when(alert, now: now), isOpen: openId == alert.id) { toggle(alert) }
                        if openId == alert.id { ServiceAlertCard(alert: alert, now: now) }
                    }
                }
                if !notices.isEmpty {
                    VStack(alignment: .leading, spacing: 4) {
                        ForEach(showsAllNotices ? notices : Array(notices.prefix(Self.noticesShown))) { alert in
                            NoticeRow(alert: alert, when: TransitAlerts.when(alert, now: now)) { toggle(alert) }
                            if openId == alert.id { ServiceAlertCard(alert: alert, now: now) }
                        }
                        if notices.count > Self.noticesShown {
                            disclosure(showsAllNotices ? t("place.transit.alerts.showLess")
                                       : t("place.transit.alerts.moreNotices", ["n": notices.count - Self.noticesShown],
                                           count: notices.count - Self.noticesShown),
                                       isOpen: showsAllNotices) { showsAllNotices.toggle() }
                        }
                    }
                }
                if !upcoming.isEmpty {
                    disclosure(t("place.transit.alerts.scheduledCount", ["n": upcoming.count], count: upcoming.count),
                               isOpen: showsScheduled) { showsScheduled.toggle() }
                    if showsScheduled {
                        ScrollView(.horizontal) {
                            HStack(spacing: 8) {
                                ForEach(upcoming) { alert in
                                    ScheduledChip(alert: alert, when: TransitAlerts.when(alert, now: now), isOpen: openId == alert.id) { toggle(alert) }
                                }
                            }
                            .scrollTargetLayout()
                        }
                        .scrollTargetBehavior(.viewAligned)
                        .scrollIndicators(.hidden)
                        .contentMargins(.horizontal, 16, for: .scrollContent)
                        .padding(.horizontal, -16)
                        if let open = upcoming.first(where: { $0.id == openId }) { ServiceAlertCard(alert: open, now: now) }
                    }
                }
            }
            .animation(.smooth, value: openId)
            .animation(.smooth, value: showsAllNotices)
            .animation(.smooth, value: showsScheduled)
            .onChange(of: (inEffect + upcoming).map(\.id)) { _, ids in
                if let openId, !ids.contains(openId) { self.openId = nil }
            }
            .onChange(of: showsAllNotices) { _, shown in
                if !shown, notices.dropFirst(Self.noticesShown).contains(where: { $0.id == openId }) { openId = nil }
            }
            .onChange(of: showsScheduled) { _, shown in
                if !shown, upcoming.contains(where: { $0.id == openId }) { openId = nil }
            }
        }
    }

    private func toggle(_ alert: ServiceAlert) {
        openId = openId == alert.id ? nil : alert.id
    }

    private func disclosure(_ label: String, isOpen: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: "chevron.right")
                    .font(.caption2.weight(.semibold))
                    .rotationEffect(.degrees(isOpen ? 90 : 0))
                Text(verbatim: label)
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
            .frame(minHeight: 32)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

extension TransitAlerts.Tone {
    var color: Color {
        switch self {
        case .severe: .red
        case .warning: .orange
        case .info: .secondary
        }
    }
}

/// A disruption in effect: a tinted row whose detail opens beneath it.
private struct DisruptionRow: View {
    let alert: ServiceAlert
    let when: String?
    let isOpen: Bool
    let action: () -> Void

    var body: some View {
        let tone = TransitAlerts.tone(alert)
        Button(action: action) {
            HStack(alignment: .firstTextBaseline, spacing: 10) {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(tone.color)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text(verbatim: TransitAlerts.label(alert)).font(.subheadline.weight(.semibold)).foregroundStyle(tone.color)
                        if let when { Text(verbatim: when).font(.subheadline).foregroundStyle(.secondary) }
                    }
                    Text(verbatim: alert.header).font(.subheadline).foregroundStyle(.primary).lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                Spacer(minLength: 0)
                Image(systemName: "chevron.down")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .rotationEffect(.degrees(isOpen ? 180 : 0))
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(tone.color.opacity(0.12), in: .rect(cornerRadius: 12, style: .continuous))
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

/// A notice in effect: "label · when — header" on one line.
private struct NoticeRow: View {
    let alert: ServiceAlert
    let when: String?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: "info.circle").foregroundStyle(.secondary)
                Text(verbatim: ([TransitAlerts.label(alert)] + (when.map { [$0] } ?? [])).joined(separator: " · "))
                    .fontWeight(.medium)
                    + Text(verbatim: " — \(alert.header)").foregroundStyle(.secondary)
            }
            .font(.footnote)
            .lineLimit(1)
            .frame(minHeight: 32)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

/// Scheduled work, as a card in the horizontal row.
private struct ScheduledChip: View {
    let alert: ServiceAlert
    let when: String?
    let isOpen: Bool
    let action: () -> Void

    var body: some View {
        let tone = TransitAlerts.tone(alert)
        Button(action: action) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 4) {
                    Image(systemName: "calendar").foregroundStyle(tone.color)
                    Text(verbatim: TransitAlerts.label(alert)).fontWeight(.semibold).lineLimit(1)
                    if let when { Text(verbatim: when).foregroundStyle(.secondary).lineLimit(1) }
                }
                .font(.caption)
                Text(verbatim: alert.header)
                    .font(.footnote)
                    .lineLimit(2, reservesSpace: true)
                    .multilineTextAlignment(.leading)
            }
            .padding(10)
            .frame(width: 190, alignment: .leading)
            .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
            .overlay {
                if isOpen { RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Theme.primary, lineWidth: 1.5) }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

/// `ServiceAlertCard.vue`: the alert in full, its header in the tone's colour and its description's line breaks kept.
struct ServiceAlertCard: View {
    let alert: ServiceAlert
    let now: Date

    @Environment(\.openInApp) private var openInApp

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(verbatim: alert.header)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(TransitAlerts.tone(alert) == .info ? Color.primary : TransitAlerts.tone(alert).color)
            if let description = alert.description?.nilIfEmpty {
                Text(verbatim: description).font(.subheadline)
            }
            HStack(spacing: 12) {
                if let category = alert.category?.nilIfEmpty { Text(verbatim: category) }
                if let timing = TransitAlerts.timing(alert, now: now) { Text(verbatim: timing) }
                if let url = SafeHref.url(alert.url) {
                    Button { openInApp(url) } label: {
                        Label("place.transit.alerts.moreInfo", systemImage: "arrow.up.right.square")
                    }
                    .buttonStyle(.borderless)
                }
            }
            .font(.caption)
            .foregroundStyle(.secondary)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12, style: .continuous))
        .transition(.opacity.combined(with: .move(edge: .top)))
    }
}

/// `ServiceAlertBadge.vue`: a route's worst alert as a small tinted mark beside its name.
struct ServiceAlertBadge: View {
    let alert: ServiceAlert

    var body: some View {
        Image(systemName: "exclamationmark.triangle.fill")
            .font(.caption)
            .foregroundStyle(TransitAlerts.tone(alert).color)
            .accessibilityLabel(Text(verbatim: TransitAlerts.label(alert)))
    }
}
