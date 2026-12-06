import SwiftUI

/// Everything in the place view outside the tabs 10b adds, as `PlacePanel.vue`.
struct PlacePanel: View {
    let place: Place?
    let loading: Bool
    let failure: PlaceStore.Failure?
    let route: AppRoute
    let onRetry: () -> Void

    @State private var isAddressExpanded = Self.launchExpanded("address")
    @State private var isHoursExpanded = Self.launchExpanded("hours")
    @State private var copied: String?
    @State private var copyCount = 0
    @State private var browser: BrowserPage?
    @State private var navigationInset: CGFloat = 0
    @State private var headerBottom: CGFloat = 0

    private let sheets = SheetStore.shared
    private let map = MapStore.shared
    private let router = Router.shared

    private static let inset: CGFloat = 12
    private static let controlSize: CGFloat = 36
    /// Below the actions, inside the sheet's floating edge.
    private static let peekMargin: CGFloat = 12

    var body: some View {
        Group {
            if let place {
                content(place)
            } else if loading {
                ScrollView { loadingSkeleton.padding(Self.inset) }
                    .overlay(alignment: .topTrailing) { sheetControls.padding(Self.inset) }
            } else {
                unavailable
                    .overlay(alignment: .topTrailing) { sheetControls.padding(Self.inset) }
            }
        }
        .environment(\.copyText) { text, message in
            UIPasteboard.general.string = text
            copyCount += 1
            withAnimation(.smooth) { copied = message }
        }
        .environment(\.openInApp) { browser = BrowserPage(url: $0) }
        .sensoryFeedback(.success, trigger: copyCount)
        .overlay(alignment: .bottom) { copyBanner }
        .task(id: copyCount) {
            guard copied != nil else { return }
            try? await Task.sleep(for: .seconds(2))
            withAnimation(.smooth) { copied = nil }
        }
        .fullScreenCover(item: $browser) { SafariView(url: $0.url).ignoresSafeArea() }
    }

    private func content(_ place: Place) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 12) {
                    PlaceHeader(place: place, trailingInset: controlsWidth + 8)
                        .overlay(alignment: .topTrailing) {
                            // Centred on the category line's 20 points.
                            sheetControls.offset(y: (20 - Self.controlSize) / 2)
                        }
                    PlaceActions(place: place, route: route)
                }
                .onGeometryChange(for: CGFloat.self) { $0.frame(in: .named(Self.space)).maxY } action: { bottom in
                    headerBottom = bottom
                    updatePeek()
                }
                PlaceDisplayChips(place: place)
                if loading {
                    loadingSkeleton
                } else {
                    PlaceGallery(place: place)
                        .padding(.horizontal, -Self.inset)
                    DetailsList(place: place, isAddressExpanded: $isAddressExpanded, isHoursExpanded: $isHoursExpanded)
                    PlaceSources(place: place)
                }
            }
            .padding(Self.inset)
            .coordinateSpace(.named(Self.space))
        }
        // The panel's own inset is the sheet's top margin, as the dashboard's search row has.
        .ignoresSafeArea(.container, edges: .top)
        .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: {
            navigationInset = $0
            updatePeek()
        }
    }

    private static let space = "place-panel"

    /// Back, when another view sits under this one, and Close. The sheet has no navigation bar, so they sit in the
    /// header beside the category line, as a Maps place card's do.
    private var sheetControls: some View {
        HStack(spacing: 8) {
            if router.canGoBack {
                Button { router.back() } label: {
                    Image(systemName: "chevron.left").frame(width: Self.controlSize - 12, height: Self.controlSize - 12)
                }
                .accessibilityLabel(Text("general.back"))
            }
            Button(role: .close) { router.home() } label: {
                Image(systemName: "xmark").frame(width: Self.controlSize - 12, height: Self.controlSize - 12)
            }
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .fontWeight(.semibold)
    }

    private var controlsWidth: CGFloat {
        router.canGoBack ? Self.controlSize * 2 + 8 : Self.controlSize
    }

    private static func launchExpanded(_ row: String) -> Bool {
        #if DEBUG
        LaunchOptions.expand?.split(separator: ",").contains { $0 == row } ?? false
        #else
        false
        #endif
    }

    /// The peek fits the header and actions under the sheet's chrome, at least 24 points below half. A height
    /// detent's sheet reaches down over the bottom safe area, so that comes off.
    private func updatePeek() {
        let half = map.screenHeight / 2
        guard half > 0, headerBottom > 0 else { return }
        let peek = min((navigationInset + headerBottom + Self.peekMargin - windowBottomInset).rounded(), half - 24)
        if sheets.measuredPeek[route] != peek { sheets.measuredPeek[route] = peek }
    }

    private var windowBottomInset: CGFloat {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first?.safeAreaInsets.bottom ?? 0
    }

    private var loadingSkeleton: some View {
        VStack(alignment: .leading, spacing: 12) {
            RoundedRectangle(cornerRadius: 8, style: .continuous)
                .fill(Color(.secondarySystemFill))
                .frame(height: 192)
                .padding(.horizontal, -Self.inset)
            Text(String(repeating: "Placeholder text line ", count: 9)).lineLimit(3)
            Text(String(repeating: "Placeholder ", count: 7)).font(.subheadline).lineLimit(2)
        }
        .redacted(reason: .placeholder)
        .shimmering()
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var unavailable: some View {
        if failure == .offline {
            ContentUnavailableView {
                Label("offline.emptyState.title", systemImage: "wifi.slash")
            } description: {
                Text("offline.emptyState.description")
            } actions: {
                Button("offline.retry", action: onRetry).buttonStyle(.bordered)
            }
        } else {
            ContentUnavailableView("place.unavailable.title", systemImage: "mappin.slash",
                                   description: Text("place.unavailable.description"))
        }
    }

    @ViewBuilder
    private var copyBanner: some View {
        if let copied {
            Label(copied, systemImage: "checkmark.circle.fill")
                .font(.subheadline.weight(.medium))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .glassEffect(.regular, in: Capsule())
                .padding(.bottom, 24)
                .transition(.move(edge: .bottom).combined(with: .opacity))
        }
    }
}
