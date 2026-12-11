import ParchmentKit
import SwiftUI

/// The app's turn arrow (exception E3), sized to the text style it sits beside.
struct ManeuverGlyph: View {
    let maneuver: String
    var exit: Int?
    @ScaledMetric private var size: CGFloat

    init(maneuver: String, exit: Int? = nil, relativeTo style: Font.TextStyle = .body, base: CGFloat = 20) {
        self.maneuver = maneuver
        self.exit = exit
        _size = ScaledMetric(wrappedValue: base, relativeTo: style)
    }

    var body: some View {
        ManeuverIconView(kind: ManeuverKind(rawValue: maneuver) ?? .straight, exit: exit, size: size)
    }
}
