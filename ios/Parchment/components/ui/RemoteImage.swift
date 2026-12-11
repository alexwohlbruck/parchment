import SwiftUI

enum RemoteImagePhase {
    case loading
    case success(Image)
    case failure
}

/// An image from the network through `ImageLoader`, which caches it across appearances.
struct RemoteImage<Content: View>: View {
    typealias Phase = RemoteImagePhase

    let url: URL?
    @ViewBuilder let content: (Phase) -> Content

    @State private var phase: Phase

    init(url: URL?, @ViewBuilder content: @escaping (Phase) -> Content) {
        self.url = url
        self.content = content
        _phase = State(initialValue: url.flatMap(ImageLoader.shared.cached).map { .success(Image(uiImage: $0)) } ?? .loading)
    }

    var body: some View {
        content(phase)
            .accessibilityIgnoresInvertColors()
            .task(id: url) {
                guard let url else {
                    phase = .failure
                    return
                }
                if let image = ImageLoader.shared.cached(url) {
                    phase = .success(Image(uiImage: image))
                    return
                }
                phase = .loading
                do {
                    let image = try await ImageLoader.shared.image(url)
                    phase = .success(Image(uiImage: image))
                } catch {
                    if !Task.isCancelled { phase = .failure }
                }
            }
    }
}
