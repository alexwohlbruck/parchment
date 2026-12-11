import ParchmentKit
import SwiftUI

/// `LinkWatch.vue`: signs a watch in with the code it shows.
struct LinkWatchView: View {
    @Environment(Router.self) private var router
    @State private var model: LinkWatchModel
    @FocusState private var codeFocused: Bool

    init(code: String?) {
        _model = State(initialValue: LinkWatchModel(code: code))
    }

    var body: some View {
        NavigationStack {
            content
                .navigationTitle("watch.link.title")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { toolbar }
        }
        .task { await model.lookUp() }
        .onChange(of: model.code) { if model.complete { Task { await model.lookUp() } } }
    }

    @ViewBuilder
    private var content: some View {
        switch model.phase {
        case .entering: entry
        case .confirming(let request): confirmation(request)
        case .done:
            ContentUnavailableView("watch.link.done", systemImage: "checkmark.circle.fill")
        }
    }

    private var entry: some View {
        @Bindable var model = model
        return Form {
            Section {
                TextField("watch.link.codeLabel", text: $model.code)
                    .font(.title2.monospaced())
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .submitLabel(.continue)
                    .focused($codeFocused)
                    .disabled(model.busy)
                    .onSubmit { Task { await model.lookUp() } }
            } footer: {
                if let failure = model.failure {
                    Text(verbatim: t(failure.key)).foregroundStyle(.red)
                }
            }
        }
        .onAppear { codeFocused = !model.complete }
    }

    private func confirmation(_ request: DeviceCodeRequest) -> some View {
        Form {
            Section {
                VStack(spacing: 8) {
                    Image(systemName: request.platform.systemImage)
                        .font(.system(size: 48))
                        .foregroundStyle(.secondary)
                        .padding(.bottom, 8)
                    Text(verbatim: t("watch.link.confirm", ["device": t(request.platform.nameKey)]))
                        .font(.title2.bold())
                        .multilineTextAlignment(.center)
                        .accessibilityAddTraits(.isHeader)
                    Text(verbatim: request.model)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
            }
        }
        .safeAreaInset(edge: .bottom) {
            PrimaryButton(title: "watch.link.signIn", busy: model.busy) { Task { await model.approve() } }
                .disabled(model.busy)
                .padding(.horizontal, 20)
                .padding(.vertical, 12)
                .background(.bar)
        }
    }

    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        switch model.phase {
        case .entering:
            ToolbarItem(placement: .cancellationAction) {
                Button("general.cancel") { router.home() }
            }
            ToolbarItem(placement: .confirmationAction) {
                if model.busy {
                    ProgressView()
                } else {
                    Button("general.continue") { Task { await model.lookUp() } }
                        .disabled(!model.complete)
                }
            }
        case .confirming:
            ToolbarItem(placement: .cancellationAction) {
                Button("general.cancel") { Task { await model.decline() } }
                    .disabled(model.busy)
            }
        case .done:
            ToolbarItem(placement: .confirmationAction) {
                Button("general.done") { router.home() }
            }
        }
    }
}
