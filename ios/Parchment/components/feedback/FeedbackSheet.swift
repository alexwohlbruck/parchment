import ParchmentKit
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

/// `FeedbackDialog.vue`: a bug or an idea for one of the server's boards, with up to four screenshots.
struct FeedbackSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var boards: [FeedbackService.Board] = []
    @State private var portalLoginEnabled = false
    @State private var loading = true
    @State private var boardId: String?
    @State private var title = ""
    @State private var content = ""
    @State private var screenshots: [FeedbackScreenshot] = []
    @State private var picked: [PhotosPickerItem] = []
    @State private var submitting = false
    @State private var openingPortal = false
    @State private var error: String?
    @AppStorage("feedback-board") private var lastBoard = ""

    private let service = FeedbackService()

    var body: some View {
        NavigationStack {
            GroupedForm {
                if loading {
                    ProgressView().frame(maxWidth: .infinity)
                } else if !boards.isEmpty {
                    Section {
                        Picker("feedback.title", selection: $boardId) {
                            ForEach(boards) { Text(verbatim: $0.name).tag(Optional($0.id)) }
                        }
                        .pickerStyle(.segmented)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                    } footer: {
                        if let description = boards.first(where: { $0.id == boardId })?.description, !description.isEmpty {
                            Text(verbatim: description)
                        }
                    }
                    Section("feedback.titleLabel") {
                        TextField("feedback.titleLabel", text: limited($title, 200), prompt: Text("feedback.titlePlaceholder"))
                    }
                    Section("feedback.contentLabel") {
                        TextField("feedback.contentLabel", text: limited($content, 9000), prompt: Text("feedback.contentPlaceholder"),
                                  axis: .vertical)
                            .lineLimit(5...12)
                    }
                    Section {
                        if !screenshots.isEmpty { thumbnails }
                        if screenshots.count < FeedbackScreenshot.limit {
                            PhotosPicker(selection: $picked, maxSelectionCount: FeedbackScreenshot.limit - screenshots.count,
                                         matching: .screenshots) {
                                Label("feedback.addScreenshot", systemImage: "photo.badge.plus")
                            }
                        }
                    }
                }
                if portalLoginEnabled {
                    Section {
                        Button("feedback.openBoard", systemImage: "arrow.up.forward.square") { openPortal() }
                            .disabled(openingPortal)
                    }
                }
                if let error {
                    Section { Text(verbatim: error).foregroundStyle(.red) }
                }
            }
            .navigationTitle("feedback.title")
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .top, spacing: 0) {
                Text("feedback.description")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 20)
                    .padding(.bottom, 4)
            }
            .toolbar {
                BarItem(placement: .cancellationAction) { Button("general.cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if submitting {
                        ProgressView()
                    } else {
                        Button("feedback.submit", action: submit)
                            .disabled(!FeedbackScreenshot.canSubmit(boardId: boardId, title: title))
                    }
                }
            }
        }
        .task { await load() }
        .onChange(of: picked) { _, items in
            guard !items.isEmpty else { return }
            picked = []
            Task { await add(items) }
        }
        .onChange(of: boardId) { _, id in if let id { lastBoard = id } }
    }

    private var thumbnails: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(screenshots.enumerated()), id: \.element.id) { i, shot in
                    if let image = UIImage(data: shot.data) {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFill()
                            .frame(width: 72, height: 72)
                            .clipShape(.rect(cornerRadius: 10))
                            .overlay(alignment: .topTrailing) {
                                Button {
                                    screenshots.removeAll { $0.id == shot.id }
                                } label: {
                                    Image(systemName: "xmark.circle.fill").symbolRenderingMode(.palette)
                                        .foregroundStyle(.white, .black.opacity(0.6))
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(Text("feedback.removeScreenshot"))
                                .padding(4)
                            }
                            .accessibilityLabel(Text(verbatim: t("feedback.screenshotAlt", ["n": i + 1])))
                    }
                }
            }
            .padding(.vertical, 4)
        }
    }

    private func limited(_ text: Binding<String>, _ max: Int) -> Binding<String> {
        Binding { text.wrappedValue } set: { text.wrappedValue = String($0.prefix(max)) }
    }

    private func load() async {
        loading = true
        do {
            let result = try await service.boards()
            boards = result.boards
            portalLoginEnabled = result.portalLoginEnabled
        } catch {
            boards = []
            portalLoginEnabled = false
            self.error = String(localized: "feedback.loadFailed")
        }
        boardId = boards.contains { $0.id == lastBoard } ? lastBoard : boards.first?.id
        loading = false
    }

    /// PNG and JPEG keep their bytes; anything else (HEIC) becomes JPEG, which the board accepts.
    private func add(_ items: [PhotosPickerItem]) async {
        var candidates: [FeedbackScreenshot] = []
        for item in items {
            guard let data = try? await item.loadTransferable(type: Data.self) else { continue }
            let types = item.supportedContentTypes
            if types.contains(.png) {
                candidates.append(FeedbackScreenshot(data: data, mimeType: "image/png"))
            } else if types.contains(.jpeg) {
                candidates.append(FeedbackScreenshot(data: data, mimeType: "image/jpeg"))
            } else if let jpeg = UIImage(data: data)?.jpegData(compressionQuality: 0.85) {
                candidates.append(FeedbackScreenshot(data: jpeg, mimeType: "image/jpeg"))
            }
        }
        let (all, problems) = FeedbackScreenshot.add(candidates, to: screenshots)
        screenshots = all
        if let problem = problems.first {
            let key: String.LocalizationValue = switch problem {
            case .type: "feedback.screenshotType"
            case .tooLarge: "feedback.screenshotTooLarge"
            case .limit: "feedback.screenshotLimit"
            }
            BannerStore.shared.error(String(localized: key))
        }
    }

    private func submit() {
        guard let boardId, FeedbackScreenshot.canSubmit(boardId: boardId, title: title) else { return }
        submitting = true
        error = nil
        Task {
            defer { submitting = false }
            do {
                let url = try await service.submit(boardId: boardId, title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                                                   content: content.trimmingCharacters(in: .whitespacesAndNewlines), screenshots: screenshots)
                dismiss()
                let view = url.map { url in
                    BannerStore.Action(title: String(localized: "feedback.viewPost")) { open(post: url) }
                }
                BannerStore.shared.show(String(localized: "feedback.submitted"), actions: view.map { [$0] } ?? [])
            } catch ApiError.status(_, let message) {
                error = message ?? String(localized: "feedback.submitFailed")
            } catch {
                self.error = String(localized: "feedback.submitFailed")
            }
        }
    }

    /// Through the signed-in portal when the server offers it, else the post's own page.
    private func open(post url: URL) {
        guard portalLoginEnabled else { return openURL(url) }
        Task { if let portal = try? await service.portalLogin(postUrl: url) { openURL(portal) } }
    }

    private func openPortal() {
        openingPortal = true
        Task {
            defer { openingPortal = false }
            do {
                openURL(try await service.portalLogin())
            } catch {
                BannerStore.shared.error(String(localized: "feedback.portalFailed"))
            }
        }
    }
}
