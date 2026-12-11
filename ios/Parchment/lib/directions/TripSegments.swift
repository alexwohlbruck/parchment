import Foundation
import ParchmentKit

// A trip's segments as each pure helper reads them, and the trip as the snapshot endpoint stores it.

extension TimelineSegment {
    nonisolated var typeSegment: TripTypeSegment {
        TripTypeSegment(mode: mode, duration: duration, waitSeconds: waitSeconds, routeType: routeType,
                        sharedVehicleType: sharedVehicleType, shared: isShared)
    }

    /// The segment in the web's `TimelineSegment` shape: the planner's object with the flattened fields on top.
    nonisolated var json: JSONValue {
        var fields = raw
        let flattened: [String: JSONValue?] = [
            "id": .string(id),
            "type": .string("route"),
            "legIndex": .number(Double(legIndex)),
            "mode": .string(mode),
            "vehicleType": .string(vehicleType),
            "ownership": .string(ownership),
            "startTime": .string(ISODate.format(startTime)),
            "endTime": .string(ISODate.format(endTime)),
            "lineName": lineName.map(JSONValue.string),
            "lineColor": lineColor.map(JSONValue.string),
            "lineTextColor": lineTextColor.map(JSONValue.string),
            "headsign": headsign.map(JSONValue.string),
            "directionLabel": directionLabel.map(JSONValue.string),
            "routeType": routeType.map(JSONValue.string),
            "end": end,
        ]
        for (key, value) in flattened {
            if let value { fields[key] = value }
        }
        return .object(fields)
    }
}

extension TripOption {
    nonisolated var typeSegments: [TripTypeSegment] { segments.map(\.typeSegment) }

    nonisolated var signatureSegments: [SignatureSegment] {
        segments.map { SignatureSegment(mode: $0.mode, lineName: $0.lineName, ownership: $0.ownership,
                                        sharedVehicleType: $0.sharedVehicleType, shared: $0.isShared) }
    }

    nonisolated var chipSegments: [ChipSegment] {
        segments.map { ChipSegment(mode: $0.mode, duration: $0.duration, waitSeconds: $0.waitSeconds, routeType: $0.routeType,
                                   lineName: $0.lineName, lineColor: $0.lineColor, lineTextColor: $0.lineTextColor, lineShape: $0.lineShape) }
    }

    nonisolated var barSegments: [BarScaleSegment] {
        segments.map { BarScaleSegment(mode: $0.mode, startTime: $0.startTime, duration: $0.duration, lineName: $0.lineName) }
    }

    nonisolated var tripType: TripType { TripType.of(typeSegments) }

    nonisolated var signature: String { TripSignature.of(signatureSegments) }

    /// The trip in the web's `TripOption` shape, as the snapshot endpoint stores it.
    nonisolated var json: JSONValue {
        var fields: [String: JSONValue] = [
            "id": .string(id),
            "mode": .string(mode),
            "vehicleType": .string(vehicleType),
            "summary": .object(["totalDuration": .number(totalDuration), "totalDistance": .number(totalDistance)]),
            "segments": .array(segments.map(\.json)),
            "startTime": .string(ISODate.format(startTime)),
            "endTime": .string(ISODate.format(endTime)),
            "isRecommended": .bool(isRecommended),
            "rank": .number(Double(rank)),
            "provider": .string("multimodal"),
            "departureProfile": departureProfile ?? .null,
        ]
        if let cost {
            fields["cost"] = .object(["total": .object(["amount": .number(cost.amount), "currency": .string(cost.currency)])])
        }
        if let co2Emissions { fields["co2Emissions"] = .number(co2Emissions) }
        if let vehicleInHand { fields["vehicleInHand"] = vehicleInHand }
        return .object(fields)
    }
}

nonisolated enum TripSnapshot {
    /// The directions query and signature the snapshot is filed under, as the web's `TripRequestQuery`.
    static func request(_ query: DirectionsUrlQuery, signature: String) -> JSONValue {
        var fields: [String: JSONValue] = ["sig": .string(signature)]
        if !query.wp.isEmpty { fields["wp"] = .array(query.wp.map(JSONValue.string)) }
        if !query.wpid.isEmpty { fields["wpid"] = .array(query.wpid.map(JSONValue.string)) }
        if let mode = query.mode { fields["mode"] = .string(mode) }
        if let sort = query.sort { fields["sort"] = .string(sort) }
        if let depart = query.depart { fields["depart"] = .string(depart) }
        return .object(fields)
    }
}
