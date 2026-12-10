import Foundation
import ParchmentKit

// The web's lib/directions/trip-signature.ts: what makes a trip "the same way to go", across re-plans and devices.

nonisolated struct SignatureSegment: Equatable, Sendable {
    var mode: String
    var lineName: String?
    var ownership: String?
    var sharedVehicleType: String?
    var shared: Bool

    init(mode: String, lineName: String? = nil, ownership: String? = nil, sharedVehicleType: String? = nil, shared: Bool? = nil) {
        self.mode = mode
        self.lineName = lineName
        self.ownership = ownership
        self.sharedVehicleType = sharedVehicleType
        self.shared = shared ?? (sharedVehicleType != nil)
    }
}

nonisolated enum TripSignature {
    static func of(_ segments: [SignatureSegment]) -> String {
        guard !segments.isEmpty else { return "" }
        let tokens = segments.compactMap { seg -> String? in
            if seg.mode == "transit" { return (seg.lineName?.nilIfEmpty ?? "transit").lowercased() }
            if seg.ownership == "shared" || seg.shared { return "share-\(seg.sharedVehicleType ?? "bike")" }
            if seg.mode == "driving" { return "drive" }
            if seg.mode == "cycling" || seg.mode == "biking" { return "bike" }
            // Walking legs are connective tissue: every trip has them.
            return nil
        }
        return tokens.isEmpty ? "walk" : tokens.joined(separator: ">")
    }
}
