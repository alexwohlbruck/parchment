import ParchmentKit
import SwiftUI

/// Street view's controls, as Look Around places them: Close and Swap on the inset's corners, and over large imagery
/// the credit and a glass toolbar to step along the sequence around a compass dial.
struct StreetViewChrome: View {
    var inset: CGRect
    var safeBottom: CGFloat

    @State private var browser: BrowserPage?
    @Environment(\.locale) private var locale
    @Environment(\.colorScheme) private var colorScheme
    @Environment(StreetViewStore.self) private var store

    var body: some View {
        ZStack(alignment: .topLeading) {
            insetButtons
                .frame(width: inset.width - 16)
                .offset(x: inset.minX + 8, y: inset.minY + 8)
                .environment(\.colorScheme, store.mapLarge ? .dark : colorScheme)
            if !store.mapLarge, store.image != nil {
                VStack(alignment: .leading, spacing: 10) {
                    Spacer()
                    attribution
                    toolbar.frame(maxWidth: .infinity)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, max(safeBottom, 12) + 8)
                .environment(\.colorScheme, .dark)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    private var insetButtons: some View {
        HStack {
            Button {
                store.mapLarge.toggle()
            } label: {
                Image(systemName: "arrow.up.left.and.arrow.down.right").frame(width: 20, height: 20)
            }
            .buttonStyle(.glass)
            .buttonBorderShape(.circle)
            .accessibilityLabel(t("map.controls.swapViews"))
            Spacer()
            Button(role: .close) { store.close() } label: { Image(systemName: "xmark").frame(width: 20, height: 20) }
                .buttonStyle(.glass)
                .buttonBorderShape(.circle)
                .accessibilityLabel(t("general.close"))
        }
    }

    @ViewBuilder
    private var attribution: some View {
        if let image = store.image {
            Menu {
                if let url = StreetViewRules.mapillaryURL(image.id) {
                    Button(t("streetView.openInMapillary"), systemImage: "arrow.up.right.square") { browser = BrowserPage(url: url) }
                }
            } label: {
                Text(verbatim: credit(image))
                    .font(.caption2)
                    .foregroundStyle(.white)
                    .shadow(color: .black.opacity(0.6), radius: 2)
                    .frame(minHeight: 44)
            }
        }
    }

    /// `Mapillary · <user> · <date>`; Mapillary is a name and stays untranslated.
    private func credit(_ image: StreetImage) -> String {
        let date = image.capturedAt.map { Date(timeIntervalSince1970: $0 / 1000).formatted(Date.FormatStyle(date: .abbreviated, time: .omitted, locale: locale)) }
        guard let creator = image.creator else { return ["Mapillary", date].compactMap { $0 }.joined(separator: " · ") }
        return "Mapillary · " + t("streetView.capturedBy", ["creator": creator, "date": date ?? ""])
    }

    private var toolbar: some View {
        GlassEffectContainer {
            HStack(spacing: 4) {
                Button { store.step(-1) } label: { Image(systemName: "chevron.backward").frame(width: 44, height: 44) }
                    .disabled(!store.canStepBack)
                    .accessibilityLabel(t("streetView.stepBack"))
                CompassDial()
                Button { store.step(1) } label: { Image(systemName: "chevron.forward").frame(width: 44, height: 44) }
                    .disabled(!store.canStepForward)
                    .accessibilityLabel(t("streetView.stepForward"))
            }
            .font(.body.weight(.semibold))
            .tint(.white)
            .padding(.horizontal, 6)
            .glassEffect(.regular.interactive(), in: .capsule)
        }
    }
}

/// The world heading as a dial: north's marker turns against the view, as Look Around's compass does. It reads the
/// heading itself, so a drag redraws only the dial.
private struct CompassDial: View {
    @Environment(StreetViewStore.self) private var store

    var body: some View {
        ZStack {
            Circle().strokeBorder(.white.opacity(0.35), lineWidth: 1.5)
            Image(systemName: "location.north.fill")
                .font(.system(size: 15, weight: .bold))
                .foregroundStyle(.red)
                .rotationEffect(.degrees(-store.heading))
        }
        .frame(width: 34, height: 34)
        .frame(width: 44, height: 44)
        .accessibilityHidden(true)
    }
}
