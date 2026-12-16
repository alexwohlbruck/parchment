import SwiftUI

extension View {
    /// A page's main actions pinned below its content, over the scroll edge as the system draws its own bars.
    func bottomActions(isPresented: Bool = true, @ViewBuilder _ actions: () -> some View) -> some View {
        safeAreaBar(edge: .bottom) {
            if isPresented {
                VStack(spacing: 8) { actions() }
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .frame(maxWidth: 560)
                    .frame(maxWidth: .infinity)
            }
        }
    }
}
