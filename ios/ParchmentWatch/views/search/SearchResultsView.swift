import ParchmentKit
import SwiftUI

/// Up to 8 places for a search (31e): name, then distance and what it is; each opens its route.
struct SearchResultsView: View {
    @State private var model: SearchModel
    @State private var contexts = WatchContextStore.shared
    @State private var session = WatchSessionStore.shared

    init(query: WatchSearchQuery) {
        _model = State(initialValue: SearchModel(query: query))
    }

    var body: some View {
        List {
            switch model.state {
            case .loading:
                ProgressView().frame(maxWidth: .infinity)
            case .offline:
                Text(t("watch.offline.search"))
                    .foregroundStyle(.secondary)
            case .results(let results) where results.isEmpty:
                Text(t("palette.commands.search.noResults"))
                    .foregroundStyle(.secondary)
            case .results(let results):
                ForEach(Array(results.enumerated()), id: \.element.id) { index, result in
                    ResultRow(result: result, line: result.line(from: model.here, units: units))
                        .handGestureShortcut(.primaryAction, isEnabled: index == 0)
                }
            }
        }
        .navigationTitle(Text(verbatim: model.query.title))
        .task { await model.run(context: contexts.context, api: session.api) }
    }

    private var units: UnitSystem { contexts.context?.settings.units ?? .device() }
}

private struct ResultRow: View {
    let result: WatchSearchResult
    let line: String?

    var body: some View {
        NavigationLink(value: WatchPage.result(result)) {
            VStack(alignment: .leading) {
                Text(verbatim: result.title)
                    .lineLimit(2)
                if let line {
                    Text(verbatim: line)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
        }
        .accessibilityElement(children: .combine)
    }
}
