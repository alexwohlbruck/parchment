import SwiftUI

/// The photo strip and its full-screen viewer, as `PlaceGallery.vue`.
struct PlaceGallery: View {
    let place: Place

    @Namespace private var zoom
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var opened: OpenedPhoto?
    /// The photo the viewer shows, which it closes back into.
    @State private var currentIndex = 0
    @State private var scrolledIndex: Int?

    static let height: CGFloat = 120

    var body: some View {
        let photos = PlaceDetails.galleryPhotos(place)
        if !photos.isEmpty {
            ScrollView(.horizontal) {
                LazyHStack(spacing: 8) {
                    ForEach(photos.indices, id: \.self) { index in
                        Button {
                            currentIndex = index
                            opened = OpenedPhoto(index: index)
                        } label: {
                            GalleryThumbnail(photo: photos[index])
                        }
                        .buttonStyle(PressScaleStyle())
                        .matchedTransitionSource(id: index, in: zoom)
                        .accessibilityLabel(Text(verbatim: t("place.gallery.viewPhoto", ["n": index + 1, "total": photos.count])))
                        .accessibilityHint(Text(photos[index].alt ?? place.name?.value ?? ""))
                        .id(index)
                    }
                }
                .scrollTargetLayout()
            }
            .contentMargins(.horizontal, 16, for: .scrollContent)
            .scrollTargetBehavior(.viewAligned)
            .scrollPosition(id: $scrolledIndex, anchor: .center)
            .scrollIndicators(.hidden)
            .frame(height: Self.height)
            .fullScreenCover(item: $opened) { opened in
                PhotoViewer(photos: photos, placeName: place.name?.value, index: opened.index) {
                    self.opened = nil
                } onPage: { current in
                    currentIndex = current
                    withAnimation { scrolledIndex = current }
                }
                .zoomTransition(sourceID: currentIndex, in: zoom, reduceMotion: reduceMotion)
            }
        }
    }
}

private struct OpenedPhoto: Identifiable {
    let index: Int
    var id: Int { index }
}

private struct GalleryThumbnail: View {
    let photo: PlacePhoto

    var body: some View {
        RemoteImage(url: URL(string: photo.url)) { phase in
            switch phase {
            case .loading:
                Color(.secondarySystemFill)
                    .frame(width: placeholderWidth)
                    .shimmering()
            case .success(let image):
                image.resizable().scaledToFill().frame(height: PlaceGallery.height).fixedSize(horizontal: true, vertical: false)
            case .failure:
                Text("place.gallery.failedToLoad")
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 16)
                    .frame(width: placeholderWidth, height: PlaceGallery.height)
                    .background(Color(.secondarySystemFill))
            }
        }
        .frame(height: PlaceGallery.height)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    /// The photo's own aspect while it loads, when the source says it.
    private var placeholderWidth: CGFloat {
        guard let width = photo.width, let height = photo.height, height > 0 else { return PlaceGallery.height * 4 / 3 }
        return PlaceGallery.height * width / height
    }
}

private struct PressScaleStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.985 : 1)
            .animation(.easeOut(duration: 0.2), value: configuration.isPressed)
    }
}

/// Full-screen photos: swipe between them, pinch or double-tap to zoom, drag down or Close to dismiss.
struct PhotoViewer: View {
    let photos: [PlacePhoto]
    let placeName: String?
    @State var index: Int
    let onClose: () -> Void
    let onPage: (Int) -> Void

    init(photos: [PlacePhoto], placeName: String?, index: Int, onClose: @escaping () -> Void, onPage: @escaping (Int) -> Void) {
        self.photos = photos
        self.placeName = placeName
        _index = State(initialValue: index)
        self.onClose = onClose
        self.onPage = onPage
    }

    var body: some View {
        TabView(selection: $index) {
            ForEach(photos.indices, id: \.self) { index in
                ZoomableImage(url: URL(string: photos[index].url), label: photos[index].alt ?? placeName ?? "")
                    .tag(index)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: photos.count > 1 ? .automatic : .never))
        .background(.black)
        .overlay(alignment: .topTrailing) {
            Button(role: .close) { onClose() } label: {
                Image(systemName: "xmark").frame(width: 24, height: 24)
            }
            .buttonStyle(.glass)
            .buttonBorderShape(.circle)
            .controlSize(.large)
            .padding()
        }
        .overlay(alignment: .bottom) { pager }
        .onChange(of: index) { _, index in onPage(index) }
        .environment(\.colorScheme, .dark)
    }

    @ViewBuilder
    private var pager: some View {
        if photos.count > 1 {
            HStack {
                Button { withAnimation { index -= 1 } } label: { Image(systemName: "chevron.left") }
                    .disabled(index == 0)
                    .accessibilityLabel("place.gallery.previousPhoto")
                Spacer()
                Button { withAnimation { index += 1 } } label: { Image(systemName: "chevron.right") }
                    .disabled(index == photos.count - 1)
                    .accessibilityLabel("place.gallery.nextPhoto")
            }
            .buttonStyle(.glass)
            .controlSize(.large)
            .padding()
        }
    }
}

/// One photo that pinches and double-taps to zoom, and pans while zoomed.
private struct ZoomableImage: View {
    let url: URL?
    let label: String

    @State private var scale: CGFloat = 1
    @State private var steadyScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var steadyOffset: CGSize = .zero

    var body: some View {
        RemoteImage(url: url) { phase in
            switch phase {
            case .success(let image):
                image.resizable().scaledToFit().accessibilityLabel(Text(label))
            case .loading:
                ProgressView()
            case .failure:
                Text("place.gallery.failedToLoad").foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .scaleEffect(scale)
        .offset(offset)
        .gesture(magnify)
        .simultaneousGesture(scale > 1 ? pan : nil)
        .onTapGesture(count: 2) {
            withAnimation(.smooth) {
                let zoomed = scale > 1
                scale = zoomed ? 1 : 2.5
                steadyScale = scale
                offset = .zero
                steadyOffset = .zero
            }
        }
    }

    private var magnify: some Gesture {
        MagnifyGesture()
            .onChanged { scale = max(1, steadyScale * $0.magnification) }
            .onEnded { _ in
                steadyScale = scale
                if scale == 1 { withAnimation(.smooth) { offset = .zero; steadyOffset = .zero } }
            }
    }

    private var pan: some Gesture {
        DragGesture()
            .onChanged { offset = CGSize(width: steadyOffset.width + $0.translation.width, height: steadyOffset.height + $0.translation.height) }
            .onEnded { _ in steadyOffset = offset }
    }
}
