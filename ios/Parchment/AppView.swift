import SwiftUI

struct AppView: View {
    @State private var sheetDetent = AppView.initialDetent

    var body: some View {
        MapView(chromeVisible: sheetDetent == .peek)
            .sheet(isPresented: .constant(true)) {
                MobileNavigation(detent: $sheetDetent)
            }
            .tint(Theme.primary)
            .onAppear { ThemeStore.shared.apply() }
    }

    private static var initialDetent: PresentationDetent {
        #if DEBUG
        switch UserDefaults.standard.string(forKey: "sheet") {
        case "half": return .medium
        case "full": return .large
        default: break
        }
        #endif
        return .peek
    }
}
