import Foundation

/// `ask.store.ts`'s reducer as pure functions over the conversation, so it tests without the UI.
nonisolated enum AskReducer {
    /// The server accepts at most this many earlier turns.
    static let maxTurns = 12

    static func start(_ exchanges: [AskExchange], question: String, skill: String?, placeId: String?, point: AskPoint?,
                      followUp: Bool, now: Date) -> [AskExchange] {
        let exchange = AskExchange(question: question, skill: skill, placeId: placeId, point: point, startedAt: now)
        return followUp ? exchanges + [exchange] : [exchange]
    }

    /// Earlier finished exchanges as model turns, so a follow-up can refer back to them; the last 12.
    static func history(_ exchanges: [AskExchange]) -> [AskTurn] {
        let turns = exchanges.filter { $0.status == .done }.flatMap { exchange in
            [AskTurn(role: "user", content: AskText.turnQuestion(exchange.question, skill: exchange.skill)),
             AskTurn(role: "assistant", content: ([exchange.text] + exchange.places.map { "\($0.place.name?.value ?? "") (\($0.place.id))" })
                .joined(separator: "\n"))]
        }
        return Array(turns.suffix(maxTurns))
    }

    static func apply(_ event: AskEvent, to exchanges: [AskExchange], now: Date) -> [AskExchange] {
        guard var current = exchanges.last else { return exchanges }
        switch event {
        case .step(let step):
            if let index = current.steps.firstIndex(where: { $0.id == step.id }) { current.steps[index] = step } else { current.steps.append(step) }
        case .draft(let id, let place):
            current.drafts.removeAll { $0.id == id }
            if let place { current.drafts.append((id, place)) }
        case .reach(let geometry):
            current.reach = geometry
        case .answer(let text, let places, let browse, let followUps, let sources):
            current.text = text
            current.places = places
            current.drafts = []
            current.browse = browse
            current.followUps = followUps
            current.sources = sources
        case .trip(let trip):
            current.trip = trip
            current.plan = .planning
        case .route(let route):
            current.route = route
        case .canvas(let canvas):
            current.canvas = canvas
        case .archived:
            return exchanges
        case .error(let message):
            return fail(exchanges, message: message, now: now)
        case .done:
            guard current.status == .running else { return exchanges }
            current.status = .done
            current.drafts = []
            current.finishedAt = now
        case .unknown:
            return exchanges
        }
        return exchanges.dropLast() + [current]
    }

    static func fail(_ exchanges: [AskExchange], message: String, now: Date) -> [AskExchange] {
        guard var current = exchanges.last else { return exchanges }
        current.status = .error
        current.error = message
        current.drafts = []
        current.finishedAt = now
        return exchanges.dropLast() + [current]
    }
}
