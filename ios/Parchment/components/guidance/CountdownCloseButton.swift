import SwiftUI

/// An offer's close button, ringed by its countdown running out.
struct CountdownCloseButton: View {
    let countdown: OfferCountdown
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            SwiftUI.TimelineView(.animation(paused: countdown.isPaused)) { context in
                ZStack {
                    Circle().trim(from: countdown.progress(at: context.date), to: 1)
                        .stroke(.secondary.opacity(0.5), style: StrokeStyle(lineWidth: 2, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                    Image(systemName: "xmark").font(.subheadline.weight(.semibold))
                }
                .frame(width: 44, height: 44)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("guidance.menu.close"))
    }
}
