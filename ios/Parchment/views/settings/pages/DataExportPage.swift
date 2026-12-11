import ParchmentKit
import SwiftUI

/// Settings → Account → Export your data (`DataExportSection.vue`): pick the modules, then hand the file to the share
/// sheet, where Save to Files keeps it.
struct DataExportPage: View {
    @State private var model = DataExportModel()
    @State private var askingForKey = false

    var body: some View {
        Form {
            Section {
                ForEach(ExportFormat.Module.allCases, id: \.self) { module in
                    Toggle(isOn: binding(module)) { row(module) }
                        .disabled(model.exporting)
                }
            } header: {
                Text("dataExport.description").textCase(nil).font(.subheadline).foregroundStyle(.secondary)
            }
        }
        .navigationTitle("dataExport.title")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button(model.allSelected ? "dataExport.selectNone" : "dataExport.selectAll") { model.toggleAll() }
                    .disabled(model.exporting)
            }
        }
        .safeAreaInset(edge: .bottom) { actions }
        .task { await model.loadPrivateCounts() }
        .sheet(isPresented: $askingForKey, onDismiss: download) { RecoveryWordsSheet(mode: .restore) }
        .sheet(item: $model.file, onDismiss: DataExportModel.removeFiles) { file in
            ActivityView(url: file.url).presentationDetents([.medium, .large])
        }
    }

    private func binding(_ module: ExportFormat.Module) -> Binding<Bool> {
        Binding {
            model.selected.contains(module)
        } set: { on in
            if on { model.selected.insert(module) } else { model.selected.remove(module) }
        }
    }

    private func row(_ module: ExportFormat.Module) -> some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(t("dataExport.modules.\(module.rawValue).title"))
                    if let count = model.privateCounts[module], count > 0 {
                        Label(t("dataExport.private", ["count": count]), systemImage: "lock.fill")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .labelStyle(.titleAndIcon)
                            .imageScale(.small)
                    }
                }
                Text(t("dataExport.modules.\(module.rawValue).description"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        } icon: {
            SettingsIcon(systemImage: Self.symbol(module))
        }
    }

    static func symbol(_ module: ExportFormat.Module) -> String {
        switch module {
        case .library: "books.vertical"
        case .routes: "point.topleft.down.to.point.bottomright.curvepath"
        case .vehicles: "car"
        case .preferences: "slider.horizontal.3"
        case .history: "clock.arrow.circlepath"
        case .friends: "person.2"
        case .integrations: "puzzlepiece.extension"
        case .osmEdits: "pencil.and.outline"
        case .account: "person.crop.circle"
        }
    }

    private var actions: some View {
        VStack(spacing: 8) {
            if model.needsKey {
                Text("dataExport.privateLocked")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
            }
            Button {
                if model.needsKey { askingForKey = true } else { download() }
            } label: {
                Label("dataExport.download", systemImage: "square.and.arrow.down")
                    .frame(maxWidth: .infinity)
                    .opacity(model.exporting ? 0 : 1)
                    .overlay { if model.exporting { ProgressView() } }
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .disabled(model.selected.isEmpty || model.exporting)
        }
        .padding(.horizontal, 20)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .frame(maxWidth: 560)
        .frame(maxWidth: .infinity)
        .background(.bar)
    }

    private func download() {
        Task { await model.export() }
    }
}
