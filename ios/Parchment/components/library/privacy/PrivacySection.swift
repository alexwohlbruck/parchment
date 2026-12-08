import SwiftUI

/// `PrivacySection.vue`: a record's current privacy and the way to switch it. Going private needs the identity on this
/// device; only the owner switches. `extra` holds what follows in the same section, such as a canvas's link.
struct PrivacySection<Extra: View>: View {
    let scheme: CollectionScheme
    let hasIdentity: Bool
    var readonly = false
    var disabled = false
    let onSwitch: (CollectionScheme) -> Void
    @ViewBuilder var extra: Extra

    private var target: CollectionScheme { scheme == .userE2ee ? .serverKey : .userE2ee }

    var body: some View {
        Section("library.privacy.label") {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text(PrivacyCopy.title(scheme))
                    Text(PrivacyCopy.description(scheme))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            } icon: {
                Image(systemName: scheme == .userE2ee ? "lock.fill" : "globe")
                    .foregroundStyle(scheme == .userE2ee ? Theme.primary : .secondary)
            }
            if !readonly {
                if target == .userE2ee && !hasIdentity {
                    Text("library.privacy.needsIdentity")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    Button(PrivacyCopy.switchTo(target)) { onSwitch(target) }
                        .disabled(disabled)
                }
            }
            extra
        }
    }
}

extension PrivacySection where Extra == EmptyView {
    init(scheme: CollectionScheme, hasIdentity: Bool, readonly: Bool = false, disabled: Bool = false, onSwitch: @escaping (CollectionScheme) -> Void) {
        self.init(scheme: scheme, hasIdentity: hasIdentity, readonly: readonly, disabled: disabled, onSwitch: onSwitch) { EmptyView() }
    }
}

/// The privacy strings, keyed by scheme as the web builds them.
enum PrivacyCopy {
    enum Kind: String { case collection, canvas }

    static func title(_ scheme: CollectionScheme) -> LocalizedStringKey {
        scheme == .userE2ee ? "library.privacy.schemes.user-e2ee.title" : "library.privacy.schemes.server-key.title"
    }

    static func description(_ scheme: CollectionScheme) -> LocalizedStringKey {
        scheme == .userE2ee ? "library.privacy.schemes.user-e2ee.description" : "library.privacy.schemes.server-key.description"
    }

    static func switchTo(_ scheme: CollectionScheme) -> LocalizedStringKey {
        scheme == .userE2ee ? "library.privacy.switchTo.user-e2ee" : "library.privacy.switchTo.server-key"
    }

    static func confirmTitle(_ kind: Kind, _ scheme: CollectionScheme) -> String {
        String(localized: String.LocalizationValue("library.privacy.confirm.\(kind.rawValue).\(scheme.rawValue).title"))
    }

    static func confirmDescription(_ kind: Kind, _ scheme: CollectionScheme) -> String {
        String(localized: String.LocalizationValue("library.privacy.confirm.\(kind.rawValue).\(scheme.rawValue).description"))
    }
}

extension View {
    /// The confirmation before a switch, then progress and the outcome as banners (`useCollectionPrivacy`). Both
    /// buttons use the normal style: nothing is destroyed either way.
    func privacySwitchConfirmation(_ kind: PrivacyCopy.Kind, target: Binding<CollectionScheme?>,
                                   perform: @escaping (CollectionScheme) async throws -> Void, completed: @escaping () -> Void = {}) -> some View {
        alert(target.wrappedValue.map { PrivacyCopy.confirmTitle(kind, $0) } ?? "",
              isPresented: Binding(get: { target.wrappedValue != nil }, set: { if !$0 { target.wrappedValue = nil } }),
              presenting: target.wrappedValue) { scheme in
            Button("general.cancel", role: .cancel) {}
            Button(PrivacyCopy.switchTo(scheme)) {
                let banners = BannerStore.shared
                banners.show(String(localized: "library.privacy.switching"), systemImage: "arrow.triangle.2.circlepath")
                Task {
                    do {
                        try await perform(scheme)
                        banners.show(String(localized: "library.privacy.switched"))
                        completed()
                    } catch {
                        banners.error(String(localized: "library.privacy.switchFailed"))
                    }
                }
            }
        } message: { scheme in
            Text(PrivacyCopy.confirmDescription(kind, scheme))
        }
    }
}
