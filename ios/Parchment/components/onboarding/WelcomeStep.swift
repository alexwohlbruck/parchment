import ParchmentKit
import SwiftUI

/// `WelcomeStep.vue`: the app's tile, then what Parchment stands for, listed as Apple's welcome screens list features.
struct WelcomeStep: View {
    private let highlights: [(key: String, systemImage: String)] = [
        ("privacy", "lock.fill"),
        ("sustainability", "leaf.fill"),
        ("community", "person.3.fill"),
    ]

    var body: some View {
        OnboardingPage {
            OnboardingHeader(title: "onboarding.welcome.title", description: "onboarding.welcome.description") {
                ParchmentTile(size: 96)
            }
            VStack(alignment: .leading, spacing: 24) {
                ForEach(highlights, id: \.key) { item in
                    HStack(alignment: .top, spacing: 16) {
                        Image(systemName: item.systemImage)
                            .font(.title2)
                            .foregroundStyle(.tint)
                            .frame(width: 36)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: t("onboarding.welcome.\(item.key)")).font(.headline)
                            Text(verbatim: t("onboarding.welcome.\(item.key)Detail"))
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
            .padding(.horizontal, 12)
            .padding(.top, 16)
        }
        .toolbar(.hidden, for: .navigationBar)
    }
}

/// `ParchmentTile.vue`: the logo on a sheet of parchment.
struct ParchmentTile: View {
    let size: CGFloat

    var body: some View {
        RoundedRectangle(cornerRadius: size * 0.225, style: .continuous)
            .fill(LinearGradient(colors: [Color(red: 0.969, green: 0.937, blue: 0.878), Color(red: 0.918, green: 0.851, blue: 0.725)],
                                 startPoint: .topLeading, endPoint: .bottomTrailing))
            .overlay {
                Image("ParchmentLogo")
                    .resizable()
                    .renderingMode(.template)
                    .scaledToFit()
                    .foregroundStyle(Color(red: 0.42, green: 0.31, blue: 0.165))
                    .padding(size * 0.27)
            }
            .overlay {
                RoundedRectangle(cornerRadius: size * 0.225, style: .continuous)
                    .strokeBorder(Color(red: 0.42, green: 0.31, blue: 0.165).opacity(0.12))
            }
            .frame(width: size, height: size)
            .shadow(color: .black.opacity(0.15), radius: 8, y: 4)
            .accessibilityHidden(true)
    }
}
