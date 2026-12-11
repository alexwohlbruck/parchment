import Foundation

/// Reading a picked file or a link into a collection (`importGeoFile`, `geo-url-import.service.ts`), off the main
/// thread. Links are fetched directly; nothing goes to the server.
final class GeoImportService {
    static let shared = GeoImportService()

    private let session: URLSession

    init(session: URLSession = .shared) {
        self.session = session
    }

    func read(file url: URL) async throws -> GeoRead.Result {
        try await Task.detached(priority: .userInitiated) {
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0
            guard size <= GeoRead.maxBytes else { throw GeoRead.ImportError(key: "tooLarge") }
            return try GeoRead.importData(Data(contentsOf: url), filename: url.lastPathComponent)
        }.value
    }

    /// The format comes from the link's extension.
    func fetch(_ link: String) async throws -> GeoRead.Result {
        guard let url = URL(string: link.trimmingCharacters(in: .whitespaces)), ["http", "https"].contains(url.scheme?.lowercased()) else {
            throw GeoRead.ImportError(key: "fetchFailed")
        }
        guard GeoRead.format(url.lastPathComponent) != nil else { throw GeoRead.ImportError(key: "unsupportedFormat") }
        let data: Data
        do {
            let (body, response) = try await session.data(from: url)
            guard (response as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? true else { throw GeoRead.ImportError(key: "fetchFailed") }
            data = body
        } catch let error as GeoRead.ImportError {
            throw error
        } catch {
            throw GeoRead.ImportError(key: "fetchFailed")
        }
        return try await Task.detached(priority: .userInitiated) { try GeoRead.importData(data, filename: url.lastPathComponent) }.value
    }
}
