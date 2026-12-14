import ParchmentKit
import SwiftUI

/// `AskThreadList.vue` as Messages lists conversations: grouped by when each was last used, swipe to remove.
struct AskThreadList: View {
    @Environment(Router.self) private var router
    private let history = AskHistoryStore.shared
    private let preferences = AskPreferencesStore.shared

    @Environment(\.locale) private var locale

    /// A ZStack stays in the layout while the history hasn't loaded, so the composer Ask insets beneath it still shows.
    var body: some View {
        let threads = history.threads
        ZStack {
            if threads.isEmpty {
                if history.hasLoaded { empty }
            } else {
                list(threads)
            }
        }
    }

    private func list(_ threads: [AskThread]) -> some View {
        List {
            ForEach(AskThreads.groups(threads, now: .now), id: \.group) { section in
                Section {
                    ForEach(section.threads) { row($0, group: section.group) }
                } header: {
                    Text(verbatim: t("ask.history.groups.\(section.group.rawValue)"))
                }
            }
            .bareRows()
        }
        .listStyle(.plain)
    }

    @ViewBuilder private var empty: some View {
        if preferences.preferences.saveHistory {
            ContentUnavailableView("ask.history.empty", systemImage: "bubble.left.and.text.bubble.right")
        } else {
            ContentUnavailableView {
                Label("ask.history.off.title", systemImage: "clock.arrow.circlepath")
            } actions: {
                Button("ask.history.off.action") { router.push(.askSettings()) }
                    .actionButton()
                    .controlSize(.small)
            }
        }
    }

    private func row(_ thread: AskThread, group: AskThreads.Group) -> some View {
        Button {
            router.push(.ask(AskQuery(thread: thread.id)))
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                HStack(alignment: .firstTextBaseline) {
                    Text(verbatim: thread.title).font(.body.weight(.medium)).lineLimit(1)
                    Spacer(minLength: 8)
                    Text(verbatim: time(thread, group: group)).font(.footnote).foregroundStyle(.secondary)
                }
                if !thread.snippet.isEmpty {
                    Text(verbatim: thread.snippet).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
            Button(role: .destructive) { history.remove(thread.id) } label: { Label("ask.history.remove", systemImage: "trash") }
        }
    }

    /// The clock time today and yesterday, the weekday this week, else the month and day.
    private func time(_ thread: AskThread, group: AskThreads.Group) -> String {
        let date = Date(timeIntervalSince1970: thread.at / 1000)
        switch group {
        case .today, .yesterday: return date.formatted(Date.FormatStyle(date: .omitted, time: .shortened).locale(locale))
        case .week: return date.formatted(Date.FormatStyle().weekday(.wide).locale(locale))
        case .month, .older: return date.formatted(Date.FormatStyle().month(.abbreviated).day().locale(locale))
        }
    }
}
