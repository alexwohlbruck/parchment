import SwiftUI

struct AppearancePage: View {
    @Bindable private var theme = ThemeStore.shared

    var body: some View {
        Form {
            Section("Theme") {
                Picker("Theme", selection: $theme.colorScheme) {
                    ForEach(ColorSchemePreference.allCases) { scheme in
                        Label(scheme.label, systemImage: scheme.systemImage).tag(scheme)
                    }
                }
                .pickerStyle(.inline)
                .labelsHidden()
            }
        }
        .navigationTitle("Appearance")
    }
}

private extension ColorSchemePreference {
    var systemImage: String {
        switch self {
        case .auto: "circle.lefthalf.filled"
        case .light: "sun.max"
        case .dark: "moon"
        }
    }
}
