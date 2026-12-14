import ParchmentKit
import SwiftUI

/// What one exchange's view asks of the page.
struct AskExchangeActions {
    var retry: (AskExchange) -> Void
    var followUp: (String) -> Void
    var browse: (QueryIntent) -> Void
    var openSource: (URL) -> Void
}

/// `AskExchange.vue`: the question as the user's bubble, then the trace, the answer, its places, sources and follow-ups.
struct AskExchangeView: View {
    @Environment(WindowScope.self) private var scope
    let exchange: AskExchange
    let isLatest: Bool
    let actions: AskExchangeActions

    @State private var browsing: URL?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            question
            AskTrace(exchange: exchange)
            if exchange.status == .error {
                ContentUnavailableView {
                    Label("ask.error", systemImage: "exclamationmark.triangle")
                } description: {
                    Text(verbatim: exchange.error ?? "")
                } actions: {
                    Button("ask.retry") { actions.retry(exchange) }
                        .buttonStyle(.bordered)
                        .controlSize(.small)
                }
                .padding(.vertical, -12)
            }
            if !exchange.text.isEmpty {
                AskAnswerText(text: exchange.text, names: exchange.places.map { $0.place.name?.value ?? $0.place.placeType?.value ?? "" },
                              reveals: exchange.status == .running)
                if exchange.status == .done {
                    HStack {
                        Spacer()
                        ContentActionsMenu(target: .askAnswer(id: "ask-\(exchange.id.uuidString)", text: exchange.text,
                                                              question: exchange.question),
                                           reportTitle: String(localized: "moderation.reportAnswer"))
                    }
                }
            }
            if let trip = exchange.trip, let plan = exchange.plan { AskTripCard(trip: trip, plan: plan) }
            if let route = exchange.route { AskRouteCard(saved: route) }
            if let canvas = exchange.canvas { AskCanvasRow(saved: canvas) }
            if exchange.isEmpty {
                ContentUnavailableView("ask.empty.title", systemImage: "mappin.slash", description: Text("ask.empty.description"))
                    .padding(.vertical, -12)
            }
            if !exchange.drafts.isEmpty {
                VStack(spacing: 0) {
                    ForEach(exchange.drafts, id: \.id) { draft in
                        PlaceRow(place: draft.place).disabled(true).padding(.horizontal, 12).padding(.vertical, 8)
                    }
                }
                .background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))
            }
            if !exchange.places.isEmpty {
                AskPlaceCards(citations: exchange.places, browsing: $browsing)
            }
            if exchange.status == .done, let browse = exchange.browse, let category = browse.category {
                Button {
                    actions.browse(browse)
                } label: {
                    HStack(spacing: 4) {
                        Text(verbatim: t("ask.seeAll", ["name": category.name]))
                        Image(systemName: "arrow.right")
                    }
                    .font(.subheadline)
                }
                .buttonStyle(.borderless)
            }
            sources
            if isLatest, exchange.status == .done, let followUps = exchange.followUps, !followUps.isEmpty {
                followUpList(followUps)
            }
        }
        .opacity(isLatest ? 1 : 0.6)
        .environment(\.openURL, OpenURLAction { url in
            guard url.scheme == AskAnswerText.scheme, let index = Int(url.host() ?? ""), exchange.places.indices.contains(index) else {
                return .systemAction
            }
            let place = exchange.places[index].place
            scope.places.open(place, route: RelatedPlaces.route(place.id))
            return .handled
        })
        .onChange(of: browsing) { _, url in
            if let url { actions.openSource(url) }
            browsing = nil
        }
    }

    private var question: some View {
        VStack(alignment: .trailing, spacing: 4) {
            if exchange.skill == AskText.findOnWebSkill {
                Label("ask.skills.findOnWeb", systemImage: "globe")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            Text(verbatim: exchange.question)
                .font(.body)
                .foregroundStyle(.white)
                .padding(.horizontal, 14)
                .padding(.vertical, 9)
                .background(Theme.primary, in: .rect(cornerRadius: 18, style: .continuous))
                .containerRelativeFrame(.horizontal, alignment: .trailing) { width, _ in width * 0.8 }
        }
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    @ViewBuilder private var sources: some View {
        if let sources = exchange.sources, !sources.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text("ask.sources").font(.footnote).foregroundStyle(.secondary)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(sources, id: \.url) { source in
                            let url = URL(string: source.url).flatMap { ["http", "https"].contains($0.scheme ?? "") ? $0 : nil }
                            Button {
                                if let url { actions.openSource(url) }
                            } label: {
                                Label(WebLink.siteName(source.url), systemImage: "globe")
                            }
                            .buttonStyle(.bordered)
                            .buttonBorderShape(.capsule)
                            .controlSize(.small)
                            .disabled(url == nil)
                            .accessibilityHint(Text(verbatim: source.title))
                        }
                    }
                }
                .scrollClipDisabled()
            }
        }
    }

    private func followUpList(_ followUps: [String]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("ask.followUps").font(.footnote).foregroundStyle(.secondary).padding(.bottom, 2)
            ForEach(Array(followUps.enumerated()), id: \.offset) { index, followUp in
                if index > 0 { Divider().padding(.leading, 28) }
                Button {
                    actions.followUp(followUp)
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "arrow.turn.down.right").foregroundStyle(.secondary)
                        Text(verbatim: followUp).font(.subheadline).multilineTextAlignment(.leading)
                        Spacer(minLength: 0)
                    }
                    .frame(minHeight: 44)
                    .contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
        }
    }
}
