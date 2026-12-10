import SwiftUI

/// `RealtimeIndicator.vue`: a live prediction's mark, as Maps marks real-time, with how far off schedule the run is.
public struct RealtimeMark: View {
    public var delay: Double?

    public init(delay: Double? = nil) {
        self.delay = delay
    }

    public var body: some View {
        HStack(spacing: 3) {
            Image(systemName: "dot.radiowaves.up.forward")
                .font(.caption2.weight(.semibold))
                .foregroundStyle(.green)
                .accessibilityLabel(Text("place.transit.realTimeData"))
            if let phrase = TransitDepartures.delayPhrase(delay) {
                Text(verbatim: phrase)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle((delay ?? 0) > 0 ? Color.red : Color.cyan)
                    .lineLimit(1)
            }
        }
    }
}
