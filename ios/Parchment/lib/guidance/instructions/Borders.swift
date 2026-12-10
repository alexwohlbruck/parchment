import Foundation
import ParchmentKit

/// Where the route enters another country, by its ISO 3166-1 alpha-3 code, or another state or province, by name.
nonisolated struct BorderCrossing: Equatable, Sendable {
    nonisolated enum Region: Equatable, Sendable {
        case country(String)
        case state(String)
    }

    var s: Double
    var region: Region
}

/// The web's `lib/guidance/instructions/borders.ts` and the announcer's border welcomes.
nonisolated enum Borders {
    /// A state entered this soon after a country is the same border, drawn a little apart in two datasets.
    private static let sameBorderMeters = 1000.0
    /// A border passed further back than this goes unwelcomed, as after a reroute.
    static let windowMeters = 300.0

    /// Read off the edges: a country entered outranks the state entered with it. Unknown stretches between don't count.
    static func crossings(_ route: NavRoute) -> [BorderCrossing] {
        var crossings: [BorderCrossing] = []
        var country: String?
        var state: String?
        for edge in route.edges {
            let edgeCountry = edge.country?.nilIfEmpty
            let edgeState = edge.state?.nilIfEmpty
            if let edgeCountry, let country, edgeCountry != country {
                crossings.append(BorderCrossing(s: edge.startDistance, region: .country(edgeCountry)))
            } else if let edgeState, let state, edgeState != state {
                let last = crossings.last
                let afterCountry = if case .country = last?.region { true } else { false }
                if !afterCountry || edge.startDistance - (last?.s ?? 0) > sameBorderMeters {
                    crossings.append(BorderCrossing(s: edge.startDistance, region: .state(edgeState)))
                }
            }
            country = edgeCountry ?? country
            state = edgeState ?? state
        }
        return crossings
    }

    /// The border just crossed at `s`, still within welcoming range. Key repeats by `Int(crossing.s.rounded())` to welcome once.
    static func due(_ crossings: [BorderCrossing], s: Double) -> BorderCrossing? {
        crossings.first { s >= $0.s && s - $0.s <= windowMeters }
    }

    /// The region's name: a state as the edges name it, a country by `countryName`. Nil leaves the border unannounced.
    static func regionName(_ crossing: BorderCrossing, countryName: (String) -> String? = { CountryCodes.name($0) }) -> String? {
        switch crossing.region {
        case .state(let name): name
        case .country(let code): countryName(code)
        }
    }

    /// "Welcome to Canada".
    static func welcome(_ region: String, translate: Translator = appTranslate) -> String {
        translate("guidance.voice.welcome", ["region": region])
    }
}
