import ParchmentKit
import SwiftUI

/// `VehicleSettingsSection.vue` in Settings → Navigation: each vehicle with its type, where it was left and whether it's
/// the active one, and the sheet to add or edit one.
struct VehicleSettingsSection: View {
    @State private var editing: VehicleEditor.Target?

    private let store = VehiclesStore.shared

    var body: some View {
        SettingsSection("settings.vehicles.title", id: "vehicles") {
            if store.vehicles.isEmpty {
                Text("settings.vehicles.empty").foregroundStyle(.secondary)
            }
            ForEach(Vehicles.settingsOrder(store.vehicles)) { vehicle in
                row(vehicle)
            }
            Button("settings.vehicles.add", systemImage: "plus") { editing = .add }
        } footer: {
            Text("settings.vehicles.description")
        }
        .sheet(item: $editing) { VehicleEditor(target: $0) }
        .task { await store.refresh() }
    }

    private func row(_ vehicle: UserVehicle) -> some View {
        HStack(spacing: 12) {
            LucideGlyph(name: Vehicles.icon(vehicle.type), size: 18)
                .foregroundStyle(.secondary)
                .frame(width: 28)
            VStack(alignment: .leading, spacing: 1) {
                Text(verbatim: Vehicles.displayName(vehicle))
                Text(verbatim: description(vehicle)).font(.footnote).foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            if vehicle.isActive {
                Text("settings.vehicles.active")
                    .font(.caption.weight(.medium))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                    .background(.fill.secondary, in: Capsule())
            }
            Menu {
                VehicleActions(vehicle: vehicle, edit: { editing = .edit(vehicle) })
            } label: {
                Label("settings.vehicles.actions.more", systemImage: "ellipsis.circle").labelStyle(.iconOnly)
            }
        }
        .frame(minHeight: 44)
        .swipeActions {
            Button("settings.vehicles.actions.delete", role: .destructive) { run { try await store.delete(vehicle.id) } }
        }
    }

    private func description(_ vehicle: UserVehicle) -> String {
        let location = Vehicles.locationLabel(vehicle)
        return vehicle.name?.nilIfEmpty == nil ? location : "\(Vehicles.typeLabel(vehicle.type)) · \(location)"
    }
}

/// A vehicle's actions, shared by Settings, the Trackers tab and the tracker page.
struct VehicleActions: View {
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let vehicle: UserVehicle
    var edit: (() -> Void)?
    var showOnMap = false

    private let store = VehiclesStore.shared

    var body: some View {
        if showOnMap, let point = vehicle.lastKnownLocation {
            Button("lookout.trackers.showOnMap", systemImage: "location") { map.frame(.fly(point, zoom: 15)) }
        }
        if !vehicle.isActive {
            Button("settings.vehicles.actions.setActive", systemImage: "checkmark") { run { try await store.activate(vehicle.id) } }
        }
        Button(edit == nil ? "lookout.trackers.setLocation" : "settings.vehicles.actions.setLocation", systemImage: "scope") {
            VehiclePick.start(vehicle)
        }
        if let edit {
            Button("settings.vehicles.actions.edit", systemImage: "pencil", action: edit)
            Button("settings.vehicles.actions.delete", systemImage: "trash", role: .destructive) { run { try await store.delete(vehicle.id) } }
        } else {
            Button("lookout.trackers.manage", systemImage: "gearshape") { router.push(.navigationSettings(section: "vehicles")) }
        }
    }
}

/// Starting a pick: from Settings it closes to the map and opens the tracker; a sheet view stays where it is. Either
/// way the screen comes back afterwards.
enum VehiclePick {
    static func start(_ vehicle: UserVehicle) {
        let router = Router.shared
        let fromSettings = router.isSettingsOpen || Router.settingsWindow.isSettingsOpen
        let route = AppRoute.trackerDetail(id: vehicle.id)
        if router.route != route { router.push(route) }
        VehiclesStore.shared.startPick(vehicle) {
            if fromSettings { router.push(.navigationSettings(section: "vehicles")) }
        }
    }
}

@MainActor private func run(_ work: @escaping () async throws -> Void) {
    Task {
        do { try await work() } catch { BannerStore.shared.error(ErrorMessage.describe(error)) }
    }
}

/// The add and edit sheet: a name, the type, and the fuel for cars, trucks and mopeds.
struct VehicleEditor: View {
    enum Target: Identifiable {
        case add
        case edit(UserVehicle)

        var id: String {
            if case .edit(let vehicle) = self { return vehicle.id }
            return "add"
        }
    }

    let target: Target

    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var type = "car"
    @State private var energy: String?
    @State private var saving = false

    var body: some View {
        NavigationStack {
            GroupedForm {
                Section {
                    TextField("settings.vehicles.form.name", text: $name, prompt: Text("settings.vehicles.form.namePlaceholder"))
                    Picker("settings.vehicles.form.type", selection: $type) {
                        ForEach(Vehicles.types, id: \.self) { Text(verbatim: Vehicles.typeLabel($0)).tag($0) }
                    }
                    if Vehicles.fuelled.contains(type) {
                        Picker("settings.vehicles.form.fuelType", selection: $energy) {
                            Text("settings.vehicles.form.fuelTypePlaceholder").tag(String?.none)
                            ForEach(Vehicles.energyTypes, id: \.self) { Text(verbatim: t("settings.vehicles.energyTypes.\($0)")).tag(String?($0)) }
                        }
                    }
                } footer: {
                    Text(isEditing ? "settings.vehicles.dialog.editDescription" : "settings.vehicles.dialog.addDescription")
                }
            }
            .pickerStyle(.menu)
            .navigationTitle(isEditing ? "settings.vehicles.dialog.editTitle" : "settings.vehicles.dialog.addTitle")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                BarItem(placement: .cancellationAction) { Button(role: .cancel) { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isEditing ? "general.save" : "general.add") { save() }.disabled(saving)
                }
            }
            .onChange(of: type) { if !Vehicles.fuelled.contains(type) { energy = nil } }
            .onAppear {
                guard case .edit(let vehicle) = target else { return }
                name = vehicle.name ?? ""
                type = vehicle.type
                energy = vehicle.energyType
            }
        }
        .presentationDetents([.medium])
    }

    private var isEditing: Bool { if case .edit = target { true } else { false } }

    private func save() {
        saving = true
        let draft = VehiclesService.Draft(type: type, energyType: Vehicles.fuelled.contains(type) ? energy : nil,
                                          name: name.trimmingCharacters(in: .whitespaces).nilIfEmpty)
        Task {
            defer { saving = false }
            do {
                if case .edit(let vehicle) = target { try await VehiclesStore.shared.update(vehicle.id, draft) } else {
                    try await VehiclesStore.shared.create(draft)
                }
                dismiss()
            } catch {
                BannerStore.shared.error(ErrorMessage.describe(error))
            }
        }
    }
}
