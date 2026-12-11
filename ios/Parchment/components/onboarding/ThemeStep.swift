import ParchmentKit
import SwiftUI

/// `ThemeStep.vue`: language, units, accent and appearance, each applied and synced as Settings does.
struct ThemeStep: View {
    @Bindable private var theme = ThemeStore.shared
    @Bindable private var app = AppStore.shared
    @Environment(\.openURL) private var openURL

    var body: some View {
        OnboardingPage {
            OnboardingHeader(title: "onboarding.theme.title", description: "onboarding.theme.description", systemImage: "paintpalette")
            FieldGroup {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                } label: {
                    LabeledContent("onboarding.theme.languageLabel") {
                        HStack(spacing: 6) {
                            Text(verbatim: AppLanguage.current.name)
                            Image(systemName: "arrow.up.forward").font(.footnote.weight(.semibold))
                        }
                        .foregroundStyle(.secondary)
                    }
                    .contentShape(.rect)
                }
                .tint(.primary)
                .fieldRow()
                Divider().padding(.leading, 16)
                LabeledContent("onboarding.theme.unitsLabel") {
                    Picker("onboarding.theme.unitsLabel", selection: $app.unitSystem) {
                        Text("onboarding.theme.metric").tag(UnitSystem.metric)
                        Text("onboarding.theme.imperial").tag(UnitSystem.imperial)
                    }
                    .pickerStyle(.segmented)
                    .fixedSize()
                }
                .fieldRow()
            }
            section("onboarding.theme.colorLabel") {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 40), spacing: 12)], spacing: 12) {
                    ForEach(AccentColor.allCases, id: \.self) { accent in
                        swatch(accent)
                    }
                }
                .padding(16)
                .background(Color(.tertiarySystemFill), in: .rect(cornerRadius: 12))
            }
            section("onboarding.theme.modeLabel") {
                Picker("onboarding.theme.modeLabel", selection: $theme.colorScheme) {
                    Text("onboarding.theme.modes.auto").tag(ColorSchemePreference.auto)
                    Text("onboarding.theme.modes.light").tag(ColorSchemePreference.light)
                    Text("onboarding.theme.modes.dark").tag(ColorSchemePreference.dark)
                }
                .pickerStyle(.segmented)
                .controlSize(.large)
            }
        }
        .navigationBarTitleDisplayMode(.inline)
    }

    private func section<Content: View>(_ title: LocalizedStringKey, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title).font(.subheadline.weight(.semibold))
            content()
        }
    }

    private func swatch(_ accent: AccentColor) -> some View {
        let selected = theme.accentColor == accent
        return Button {
            theme.accentColor = accent
        } label: {
            Circle()
                .fill(accent.swatch)
                .frame(width: 32, height: 32)
                .overlay {
                    if selected {
                        Image(systemName: "checkmark").font(.footnote.weight(.bold)).foregroundStyle(.white)
                    }
                }
                .padding(3)
                .overlay { Circle().strokeBorder(selected ? accent.swatch : .clear, lineWidth: 2) }
                .frame(width: 44, height: 44)
                .contentShape(.circle)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(accent.label))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
