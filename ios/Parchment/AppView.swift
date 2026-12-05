import SwiftUI

struct AppView: View {
    @State private var sheetDetent = AppView.initialDetent

    private let auth = AuthStore.shared
    private let servers = ServerStore.shared
    private let router = Router.shared

    var body: some View {
        Group {
            if auth.isSignedIn {
                MapView(chromeVisible: sheetDetent == .peek)
                    .sheet(isPresented: .constant(true)) {
                        MobileNavigation(detent: $sheetDetent)
                    }
                    .task { await auth.refresh() }
            } else {
                SignInView()
            }
        }
        .tint(Theme.primary)
        .onAppear { ThemeStore.shared.apply() }
        .onChange(of: servers.selected) { _, server in auth.restore(for: server) }
        .onChange(of: auth.isSignedIn) { _, signedIn in
            if !signedIn { router.dismiss() }
        }
    }

    private static var initialDetent: PresentationDetent {
        #if DEBUG
        switch LaunchOptions.sheet {
        case "half": return .medium
        case "full": return .large
        default: break
        }
        #endif
        return .peek
    }
}
