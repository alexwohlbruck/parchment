import ParchmentKit
import SwiftUI

/// Search (31e): the system's input sheet (dictation, Scribble, keyboard) over the recents and eight quick categories.
struct SearchView: View {
    @State private var contexts = WatchContextStore.shared
    @State private var router = WatchRouter.shared

    var body: some View {
        List {
            TextFieldLink(prompt: Text(t("general.search"))) {
                Label(t("general.search"), systemImage: "magnifyingglass")
            } onSubmit: { text in
                let query = text.trimmingCharacters(in: .whitespacesAndNewlines)
                if !query.isEmpty { router.path.append(.results(.text(query))) }
            }
            .handGestureShortcut(.primaryAction)
            if let recents = contexts.context?.recents, !recents.isEmpty {
                Section(contexts.hasPhoneRecents ? t("general.recents") : t("watch.recents.onWatch")) {
                    ForEach(Array(recents.prefix(WatchContextTrim.maxRecents).enumerated()), id: \.offset) { _, recent in
                        RecentRow(recent: recent)
                    }
                }
            }
            Section(t("palette.commands.search.groups.categories")) {
                ForEach(WatchCategory.quick) { category in
                    NavigationLink(value: WatchPage.results(.category(category))) {
                        Label(t(category.labelKey), systemImage: category.symbol)
                    }
                }
            }
        }
        .navigationTitle(t("general.search"))
        #if DEBUG
        .task {
            guard let typed = LaunchFixture.typed("search"), router.path.last == .search else { return }
            try? await Task.sleep(for: .seconds(2))
            router.path.append(.results(.text(typed)))
        }
        #endif
    }
}
