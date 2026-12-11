import ParchmentKit
import SwiftUI

/// `StreetImageryPeek.vue`, as Look Around's thumbnail over Maps: the nearest street photo to the open place, floating
/// over the map at the leading edge just above the sheet, opening street view facing the place.
struct StreetImageryPeek: View {
    @Environment(PlaceStore.self) private var placeStore
    @Environment(StreetViewStore.self) private var streetView
    private static let size = CGSize(width: 128, height: 80)

    @State private var preview: StreetImageryPreview?
    /// The place the preview was found for, so it survives street view covering the place.
    @State private var previewKey: String?
    @State private var failed = false
    @State private var frame = CGRect.zero
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router

    var body: some View {
        let center = placeCenter
        GeometryReader { geo in
            ZStack(alignment: .bottomLeading) {
                if let preview, !failed, let center, previewKey == StreetViewRules.previewKey(center), !map.isCoveredPastHalf {
                    button(preview, target: center)
                        .padding(.leading, map.isWide ? map.floatingCardTrailing + FloatingSheetMetrics.margin : geo.safeAreaInsets.leading + 8)
                        .padding(.bottom, map.isWide ? geo.safeAreaInsets.bottom + FloatingSheetMetrics.margin + 32
                                                     : max(map.contentSheetCover, geo.safeAreaInsets.bottom) + 8)
                    .transition(streetView.returnedToPeek ? .identity : reduceMotion ? .opacity : .asymmetric(
                        insertion: .opacity.combined(with: .offset(y: 8)).animation(.easeOut(duration: 0.3)),
                        removal: .opacity.combined(with: .offset(y: 8)).animation(.easeIn(duration: 0.2))))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
            .ignoresSafeArea()
        }
        .animation(.easeOut(duration: 0.3), value: preview?.imageId)
        .animation(.easeInOut(duration: 0.25), value: map.isCoveredPastHalf)
        .task(id: center.map(StreetViewRules.previewKey)) {
            guard let center else { return }
            let key = StreetViewRules.previewKey(center)
            guard key != previewKey else { return }
            failed = false
            let answer = await StreetImageryService.shared.preview(at: center)
            if !Task.isCancelled { preview = answer; previewKey = key }
        }
    }

    /// The open place's centre, on a place route with street view closed.
    private var placeCenter: Coordinates? {
        switch router.route {
        case .place, .placeProvider, .placeLocation, .placeCoords: placeStore.currentPlace?.geometry?.value.center
        default: nil
        }
    }

    private func button(_ preview: StreetImageryPreview, target: Coordinates?) -> some View {
        Button {
            let origin = reduceMotion || frame.isEmpty ? nil : StreetPeekOrigin(frame: frame, thumbUrl: preview.thumbUrl)
            streetView.open(StreetViewRequest(imageId: preview.imageId, position: preview.point, target: target), from: origin)
        } label: {
            AsyncImage(url: URL(string: preview.thumbUrl), transaction: Transaction(animation: .easeOut(duration: 0.5))) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().scaledToFill().transition(.opacity.combined(with: .scale(scale: 1.04)))
                case .failure:
                    Color.clear.onAppear { failed = true }
                default:
                    Color(.secondarySystemFill)
                }
            }
            .frame(width: Self.size.width, height: Self.size.height)
            .clipShape(.rect(cornerRadius: 12, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(Color(.separator), lineWidth: 0.5))
            .overlay(alignment: .bottomLeading) {
                Image(systemName: "binoculars.fill")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 20, height: 20)
                    .background(.black.opacity(0.55), in: .circle)
                    .padding(6)
            }
            .shadow(color: .black.opacity(0.2), radius: 6, y: 2)
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame = $0 }
        }
        .buttonStyle(PressScaleStyle())
        .accessibilityLabel(t("streetView.previewLabel"))
    }
}
