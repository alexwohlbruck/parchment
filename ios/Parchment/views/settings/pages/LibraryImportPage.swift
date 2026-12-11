import ParchmentKit
import SwiftUI
import UniformTypeIdentifiers

/// Settings → Account → Import from other maps (`LibraryImportSection.vue`): a Takeout file or an Apple Maps guide
/// link, then which lists to keep, then what was saved.
struct LibraryImportPage: View {
    static let takeoutURL = URL(string: "https://takeout.google.com/settings/takeout/custom/local_actions,save")!

    @State private var model = LibraryImportModel()
    @State private var choosingFile = false
    @State private var guideLink = ""
    @Environment(\.colorScheme) private var colorScheme

    private let identity = IdentityStore.shared

    var body: some View {
        Form {
            switch model.step {
            case .pick: pick
            case .reading, .saving: working
            case .review: review
            case .done: done
            }
        }
        .navigationTitle("libraryImport.title")
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(model.step == .review || model.step == .saving)
        .toolbar {
            if model.step == .review {
                ToolbarItem(placement: .cancellationAction) {
                    Button("libraryImport.review.cancel", role: .cancel) { model.reset() }
                }
            }
        }
        .safeAreaInset(edge: .bottom) { bottomBar }
        .fileImporter(isPresented: $choosingFile, allowedContentTypes: [.zip, .commaSeparatedText, .json], allowsMultipleSelection: true) { result in
            guard case .success(let urls) = result, !urls.isEmpty else { return }
            let picked = urls.compactMap { url -> (name: String, data: Data)? in
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                return (try? Data(contentsOf: url)).map { (url.lastPathComponent, $0) }
            }
            Task { await model.importGoogleTakeout(picked) }
        }
        .onChange(of: colorScheme, initial: true) { model.dark = colorScheme == .dark }
        .animation(.default, value: model.step)
        #if DEBUG
        .task { model.installFixture(LaunchOptions.settingsSheet) }
        #endif
    }

    // MARK: pick

    @ViewBuilder private var pick: some View {
        Section {
            Button { choosingFile = true } label: {
                Label { Text("libraryImport.google.choose") } icon: { brand("brand-googlemaps") }
            }
        } header: {
            Text("libraryImport.google.title")
        } footer: {
            Text(takeoutSteps)
        }

        Section {
            HStack(spacing: 12) {
                brand("brand-apple")
                TextField("libraryImport.apple.placeholder", text: $guideLink)
                    .keyboardType(.URL)
                    .textContentType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.go)
                    .onSubmit(importGuide)
                Button("libraryImport.apple.import", action: importGuide)
                    .disabled(guideLink.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        } header: {
            Text("libraryImport.apple.title")
        } footer: {
            Text("libraryImport.apple.steps")
        }

        if let failure = model.failure {
            Section { failureText(failure) }
        }
    }

    private var takeoutSteps: AttributedString {
        let link = "[\(t("libraryImport.google.takeout"))](\(Self.takeoutURL.absoluteString))"
        return (try? AttributedString(markdown: t("libraryImport.google.steps", ["takeout": link])))
            ?? AttributedString(t("libraryImport.google.steps", ["takeout": t("libraryImport.google.takeout")]))
    }

    private func brand(_ name: String) -> some View {
        Image(name)
            .renderingMode(.template)
            .resizable()
            .scaledToFit()
            .frame(width: 20, height: 20)
            .foregroundStyle(name == "brand-apple" ? Color.primary : Color(red: 0x42 / 255, green: 0x85 / 255, blue: 0xF4 / 255))
            .accessibilityHidden(true)
    }

    private func importGuide() {
        let link = guideLink.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !link.isEmpty else { return }
        Task { await model.importAppleGuide(link) }
    }

    private func failureText(_ failure: LibraryImportModel.Failure) -> some View {
        Label(t("libraryImport.failures.\(failure.rawValue)"), systemImage: "exclamationmark.triangle.fill")
            .foregroundStyle(.red)
            .font(.subheadline)
    }

    // MARK: working

    private var working: some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                if model.progress.total > 0 {
                    ProgressView(value: Double(model.progress.done), total: Double(model.progress.total))
                    Text(t(model.step == .reading ? "libraryImport.finding" : "libraryImport.saving",
                           ["done": model.progress.done, "total": model.progress.total]))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .monospacedDigit()
                } else {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("libraryImport.reading").foregroundStyle(.secondary)
                    }
                }
            }
            .padding(.vertical, 6)
        }
    }

    // MARK: review

    @ViewBuilder private var review: some View {
        Section {
            ForEach(model.lists, id: \.key) { list in
                Toggle(isOn: selection(list.key)) { listRow(list) }
            }
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                if !model.labeled.isEmpty {
                    Text(t("libraryImport.review.frequents", ["names": model.labeled.map(\.name).joined(separator: ", ")]))
                }
                if model.selectedGuessed > 0 {
                    Text(t("libraryImport.review.guessed", ["count": model.selectedGuessed], count: model.selectedGuessed))
                }
            }
        }

        Section {
            PrivacyPicker(scheme: $model.scheme, privateAvailable: identity.status == .ready)
                .listRowInsets(EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8))
        }
    }

    private func selection(_ key: String) -> Binding<Bool> {
        Binding {
            model.selectedLists.contains(key)
        } set: { on in
            if on { model.selectedLists.insert(key) } else { model.selectedLists.remove(key) }
        }
    }

    private func listRow(_ list: ImportList) -> some View {
        let counts = model.counts(list)
        let found = counts.total - counts.missing
        var detail = t("libraryImport.review.places", ["count": found], count: found)
        if counts.missing > 0 { detail += " · " + t("libraryImport.review.missing", ["count": counts.missing], count: counts.missing) }
        return VStack(alignment: .leading, spacing: 2) {
            Text(LibraryImportModel.listName(list)).lineLimit(1)
            Text(detail).font(.footnote).foregroundStyle(.secondary)
        }
    }

    // MARK: done

    @ViewBuilder private var done: some View {
        if let result = model.result {
            Section {
                VStack(alignment: .leading, spacing: 4) {
                    Text(Self.headline(result)).font(.headline)
                    if let details = Self.details(result) {
                        Text(details).font(.subheadline).foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 4)
                if let failure = model.failure { failureText(failure) }
            }
            if !model.unmapped.isEmpty {
                ImportNotesPicker(places: model.unmapped, outcomes: model.noteOutcomes, busy: model.notingPlaces) { picked in
                    Task { await model.leaveNotes(picked) }
                }
            }
        }
    }

    static func headline(_ result: LibraryImportModel.Result) -> String {
        let imported = result.places + result.frequents
        if imported > 0 { return t("libraryImport.done.places", ["count": imported], count: imported) }
        return t(result.alreadySaved > 0 ? "libraryImport.done.nothingNew" : "libraryImport.done.none")
    }

    static func details(_ result: LibraryImportModel.Result) -> String? {
        let parts = [("lists", result.lists), ("frequents", result.frequents), ("alreadySaved", result.alreadySaved), ("notFound", result.notFound)]
            .filter { $0.1 > 0 }
            .map { t("libraryImport.done.\($0.0)", ["count": $0.1], count: $0.1) }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    // MARK: actions

    @ViewBuilder private var bottomBar: some View {
        switch model.step {
        case .review:
            barButton("libraryImport.review.save", prominent: true) { Task { await model.save() } }
                .disabled(!model.canSave)
        case .done:
            barButton("libraryImport.done.again", prominent: false) { model.reset() }
        default:
            EmptyView()
        }
    }

    private func barButton(_ title: LocalizedStringKey, prominent: Bool, action: @escaping () -> Void) -> some View {
        Group {
            if prominent {
                Button(action: action) { Text(title).frame(maxWidth: .infinity) }.buttonStyle(.borderedProminent)
            } else {
                Button(action: action) { Text(title).frame(maxWidth: .infinity) }.buttonStyle(.bordered)
            }
        }
        .controlSize(.large)
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity)
        .background(.bar)
    }
}
