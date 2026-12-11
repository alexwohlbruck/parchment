import ParchmentKit
import SwiftUI
import UIKit
import WidgetKit

struct WantToGoEntry: TimelineEntry {
    enum Content {
        case picks(list: String, [WantToGoPick], more: Bool)
        case signedOut, nothingOpen
    }

    let date: Date
    let content: Content
}

/// Saved places open now and near the last fix, from the app's feed; a new pick every hour, or on Next.
struct WantToGoProvider: TimelineProvider {
    static let kind = "want-to-go"

    func placeholder(in context: Context) -> WantToGoEntry { WantToGoEntry(date: .now, content: .nothingOpen) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (WantToGoEntry) -> Void) {
        completion(entry(now: .now))
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<WantToGoEntry>) -> Void) {
        let now = Date.now
        completion(Timeline(entries: [entry(now: now)], policy: .after(now.addingTimeInterval(3600))))
    }

    private func entry(now: Date) -> WantToGoEntry {
        guard PlatformSnapshotFile.read() != nil else { return WantToGoEntry(date: now, content: .signedOut) }
        let feed = WidgetFeedFile.read()
        let picks = WantToGo.picks(feed.wantToGo, here: WidgetLocation.last, now: now)
        guard !picks.isEmpty else { return WantToGoEntry(date: now, content: .nothingOpen) }
        let offset = WidgetCycle.offset(Self.kind, now: now) % picks.count
        let rotated = Array(picks[offset...] + picks[..<offset])
        return WantToGoEntry(date: now, content: .picks(list: feed.wantToGoList ?? "", rotated, more: picks.count > 1))
    }
}

struct WantToGoWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: WantToGoProvider.kind, provider: WantToGoProvider()) { entry in
            WantToGoView(entry: entry)
        }
        .configurationDisplayName("platform.widget.wantToGo.title")
        .description("platform.widget.wantToGo.description")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
        .contentMarginsDisabled()
    }
}

/// "Open until 10 PM" and "12 min walk", either when known.
private func details(_ pick: WantToGoPick) -> [String] {
    [pick.closes.map { t("platform.widget.wantToGo.openUntil", ["time": WidgetText.time($0)]) },
     pick.walk.map { t("platform.widget.wantToGo.walk", ["duration": DurationFormat.long(max(60, $0))]) }].compactMap { $0 }
}

private func detail(_ pick: WantToGoPick) -> String { details(pick).joined(separator: " · ") }

/// Read at 3×, so the widget archive stays under WidgetKit's image size cap.
private func photo(_ pick: WantToGoPick) -> UIImage? {
    pick.place.photo.flatMap(AppGroup.read).flatMap { UIImage(data: $0, scale: 3) }
}

private struct WantToGoView: View {
    let entry: WantToGoEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut:
            WidgetMessage(text: "platform.widget.signIn").padding().containerBackground(.fill.tertiary, for: .widget)
        case .nothingOpen:
            WidgetMessage(text: "platform.widget.wantToGo.none", systemImage: "star.fill").padding().containerBackground(.fill.tertiary, for: .widget)
        case .picks(_, let picks, let more):
            switch family {
            case .systemSmall:
                Hero(pick: picks[0], more: more, compact: true)
                    .widgetURL(AppLinks.path(picks[0].place.path))
                    .containerBackground(for: .widget) { Color.black }
            case .systemLarge:
                VStack(spacing: 0) {
                    Hero(pick: picks[0], more: more, compact: false).frame(maxHeight: .infinity).widgetURL(AppLinks.path(picks[0].place.path))
                    PickList(list: nil, picks: Array(picks.dropFirst().prefix(3)), more: false).padding(16).frame(height: 190)
                }
                .containerBackground(.fill.tertiary, for: .widget)
            default:
                PickList(list: nil, picks: Array(picks.prefix(3)), more: more).padding(14).containerBackground(.fill.tertiary, for: .widget)
            }
        }
    }
}

private struct NextButton: View {
    var body: some View {
        Button(intent: NextWidgetItemIntent(widget: WantToGoProvider.kind)) {
            Image(systemName: "arrow.forward.circle.fill").font(.title3).symbolRenderingMode(.hierarchical)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("platform.widget.next"))
    }
}

/// The place's photo filling the widget, its name and when it closes over a scrim.
private struct Hero: View {
    let pick: WantToGoPick
    let more: Bool
    let compact: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack {
                Spacer()
                if more { NextButton().foregroundStyle(.white) }
            }
            Spacer(minLength: 0)
            Text(verbatim: pick.place.name).font(compact ? .headline : .title2.weight(.bold)).foregroundStyle(.white).lineLimit(2)
            ForEach(details(pick), id: \.self) { line in
                Text(verbatim: line).font(.caption.weight(.medium)).foregroundStyle(.white.opacity(0.85)).lineLimit(1)
            }
        }
        .padding(compact ? 14 : 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .background {
            ZStack {
                if let image = photo(pick) {
                    Image(uiImage: image).resizable().widgetAccentedRenderingMode(.desaturated).scaledToFill()
                } else {
                    LinearGradient(colors: [Color.accentColor, Color.accentColor.opacity(0.6)], startPoint: .topLeading, endPoint: .bottomTrailing)
                }
                LinearGradient(colors: [.black.opacity(0.05), .black.opacity(0.65)], startPoint: .center, endPoint: .bottom)
            }
        }
        .clipped()
    }
}

private struct PickList: View {
    /// Shown as a header with Next beside it; without one, Next sits by the first place.
    let list: String?
    let picks: [WantToGoPick]
    let more: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let list {
                HStack(spacing: 5) {
                    Image(systemName: "star.fill").font(.caption2.weight(.semibold)).foregroundStyle(.tint).widgetAccentable()
                    Text(verbatim: list).font(.footnote.weight(.semibold)).foregroundStyle(.secondary).lineLimit(1)
                    Spacer(minLength: 0)
                    if more { NextButton().foregroundStyle(.secondary) }
                }
            }
            ForEach(Array(picks.enumerated()), id: \.element.id) { index, pick in
                Link(destination: AppLinks.path(pick.place.path)) {
                    HStack(spacing: 10) {
                        Group {
                            if let image = photo(pick) {
                                Image(uiImage: image).resizable().widgetAccentedRenderingMode(.desaturated).scaledToFill()
                            } else {
                                Color.accentColor.opacity(0.25).overlay { Image(systemName: "star.fill").foregroundStyle(.tint) }
                            }
                        }
                        .frame(width: 36, height: 36)
                        .clipShape(.rect(cornerRadius: 8))
                        VStack(alignment: .leading, spacing: 1) {
                            Text(verbatim: pick.place.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Text(verbatim: detail(pick)).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        if index == 0, list == nil, more { NextButton().foregroundStyle(.secondary) }
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}
