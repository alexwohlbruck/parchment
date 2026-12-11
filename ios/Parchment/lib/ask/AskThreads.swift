import Foundation
import ParchmentKit

/// Port of `web/src/lib/ask/ask-threads.ts`: conversations as history keeps them, in the web's JSON so both read the
/// same `ask-threads` blob.
nonisolated enum AskThreads {
    static let maxEntries = 100
    static let keepDaysOptions = [1, 7, 30, 90, 365, 0]
    private static let dayMs = 86_400_000.0

    enum Group: String, CaseIterable, Sendable { case today, yesterday, week, month, older }

    private static func json<T: Encodable>(_ value: T?) -> JSONValue? {
        guard let value, let data = try? JSONEncoder().encode(value) else { return nil }
        return try? JSONValue(data: data)
    }

    private static func ms(_ date: Date) -> JSONValue { .number((date.timeIntervalSince1970 * 1000).rounded()) }

    /// What a place card needs, without reviews, photos and widgets.
    static func compact(_ place: Place) -> Place {
        var kept = Place(id: place.id)
        kept.externalIds = place.externalIds
        kept.name = place.name
        kept.placeType = place.placeType
        kept.icon = place.icon
        kept.geometry = place.geometry
        kept.address = place.address
        if let contact = place.contactInfo {
            var info = ContactInfo()
            info.phone = contact.phone
            info.website = contact.website
            kept.contactInfo = info
        }
        kept.openingHours = place.openingHours
        kept.ratings = place.ratings
        kept.summary = place.summary
        kept.timezone = place.timezone
        kept.sources = place.sources
        kept.lastUpdated = place.lastUpdated
        kept.createdAt = place.createdAt
        return kept
    }

    /// An answered exchange as history keeps it; a trip's plan goes stale, so only its ends are kept.
    static func savedExchange(_ exchange: AskExchange) -> JSONValue {
        var row: [String: JSONValue] = [
            "question": .string(exchange.question), "text": .string(exchange.text), "status": .string("done"),
            "steps": json(exchange.steps) ?? .array([]), "startedAt": ms(exchange.startedAt),
            "places": .array(exchange.places.map { .object(["place": json(compact($0.place)) ?? .null, "reason": .string($0.reason)]) }),
        ]
        if let skill = exchange.skill { row["skill"] = .string(skill) }
        if let placeId = exchange.placeId { row["placeId"] = .string(placeId) }
        if let point = json(exchange.point) { row["point"] = point }
        if let browse = json(exchange.browse) { row["browse"] = browse }
        if let followUps = exchange.followUps { row["followUps"] = .array(followUps.map(JSONValue.string)) }
        if let sources = json(exchange.sources) { row["sources"] = sources }
        if let finished = exchange.finishedAt { row["finishedAt"] = ms(finished) }
        if let route = exchange.route { row["route"] = .object(["id": .string(route.id), "name": .string(route.name)]) }
        if let canvas = exchange.canvas { row["canvas"] = .object(["id": .string(canvas.id), "name": .string(canvas.name)]) }
        if let trip = exchange.trip {
            var ends: [String: JSONValue] = ["from": json(trip.from) ?? .null, "to": json(trip.to) ?? .null, "kind": .string(trip.kind)]
            if let stops = json(trip.stops) { ends["stops"] = stops }
            if let time = json(trip.time) { ends["time"] = time }
            if let lines = trip.lines { ends["lines"] = .array(lines.map(JSONValue.string)) }
            row["trip"] = .object(ends)
            row["plan"] = .null
        }
        return .object(row)
    }

    /// `savedThread`: the answered exchanges, titled by the first question; nil with none answered.
    static func savedThread(id: String, createdAt: Date, exchanges: [AskExchange], now: Date) -> AskThread? {
        let answered = exchanges.filter { $0.status == .done }
        guard let first = answered.first else { return nil }
        return AskThread(row: ["id": .string(id), "title": .string(first.question), "createdAt": ms(createdAt), "at": ms(now),
                               "exchanges": .array(answered.map(savedExchange))])
    }

    /// A saved exchange back as one the conversation can show; it never runs again.
    static func exchange(_ json: JSONValue) -> AskExchange? {
        guard let question = json["question"]?.stringValue else { return nil }
        let date = { (key: String) in json[key]?.numberValue.map { Date(timeIntervalSince1970: $0 / 1000) } }
        var exchange = AskExchange(question: question, skill: json["skill"]?.stringValue, placeId: json["placeId"]?.stringValue,
                                   point: json["point"]?.decode(AskPoint.self), startedAt: date("startedAt") ?? .now)
        exchange.steps = json["steps"]?.decode([LenientElement<AskStep>].self)?.compactMap(\.value) ?? []
        exchange.text = json["text"]?.stringValue ?? ""
        exchange.places = (json["places"]?.arrayValue ?? []).compactMap { $0.decode(AskCitation.self) }
        exchange.browse = json["browse"]?.decode(QueryIntent.self)
        exchange.followUps = json["followUps"]?.stringArrayValue
        exchange.sources = json["sources"]?.decode([AskSource].self)
        exchange.trip = json["trip"]?.decode(AskTrip.self)
        exchange.plan = exchange.trip == nil ? nil : .planning
        exchange.route = saved(json["route"])
        exchange.canvas = saved(json["canvas"])
        exchange.finishedAt = date("finishedAt")
        exchange.status = .done
        return exchange
    }

    private static func saved(_ json: JSONValue?) -> AskSaved? {
        guard let id = json?["id"]?.stringValue else { return nil }
        return AskSaved(id: id, name: json?["name"]?.stringValue ?? "")
    }

    /// Past the history length; 0 keeps it forever.
    static func isExpired(_ thread: AskThread, keepDays: Int, now: Date) -> Bool {
        keepDays > 0 && now.timeIntervalSince1970 * 1000 - thread.at > Double(keepDays) * dayMs
    }

    /// `threadGroups`: by how long ago each was last used, in local calendar days, newest first.
    static func groups(_ threads: [AskThread], now: Date, calendar: Calendar = .current) -> [(group: Group, threads: [AskThread])] {
        let today = calendar.startOfDay(for: now).timeIntervalSince1970 * 1000
        func group(_ at: Double) -> Group {
            if at >= today { return .today }
            if at >= today - dayMs { return .yesterday }
            if at >= today - 6 * dayMs { return .week }
            if at >= today - 29 * dayMs { return .month }
            return .older
        }
        var grouped: [Group: [AskThread]] = [:]
        var order: [Group] = []
        for thread in threads.sorted(by: { $0.at > $1.at }) {
            let key = group(thread.at)
            if grouped[key] == nil { order.append(key) }
            grouped[key, default: []].append(thread)
        }
        return order.map { ($0, grouped[$0] ?? []) }
    }
}
