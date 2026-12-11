import SwiftUI

/// A view still to be built: "Coming soon", and in debug builds the params it will be built from.
struct PlaceholderPage: View {
    let route: AppRoute

    var body: some View {
        ScrollView {
            ComingSoon(details: route.debugParams)
                .padding(.horizontal, 20)
                .padding(.vertical, 8)
        }
    }
}

extension AppRoute {
    /// A debug build's look at the route's params, e.g. `type=node, id=1`.
    var debugParams: String? {
        #if DEBUG
        guard let payload = Mirror(reflecting: self).children.first else { return nil }
        let pairs = Self.flatten(payload.value, label: nil)
        return pairs.isEmpty ? nil : pairs.joined(separator: ", ")
        #else
        return nil
        #endif
    }

    private static func flatten(_ value: Any, label: String?) -> [String] {
        let mirror = Mirror(reflecting: value)
        switch mirror.displayStyle {
        case .optional:
            return mirror.children.first.map { flatten($0.value, label: label) } ?? []
        case .tuple, .struct, .dictionary:
            return mirror.children.flatMap { child in
                if mirror.displayStyle == .dictionary, let pair = child.value as? (key: String, value: String) {
                    return ["\(pair.key)=\(pair.value)"]
                }
                return flatten(child.value, label: child.label)
            }
        default:
            return ["\(label ?? "value")=\(value)"]
        }
    }
}
