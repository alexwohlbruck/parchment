import ParchmentKit
import SwiftUI
import WatchKit

/// A place page (31o): what it is, whether it's open, its hours, Call, the address, a map, Save, and Directions.
struct PlaceView: View {
    @State private var model: PlaceModel
    @State private var session = WatchSessionStore.shared
    @State private var router = WatchRouter.shared
    private let recent: Bool

    /// `recent` adds the place to the watch's recents, for one opened from search.
    init(place: WatchPlaceRef, recent: Bool = false) {
        _model = State(initialValue: PlaceModel(ref: place))
        self.recent = recent
    }

    var body: some View {
        let page = model.page
        List {
            Header(page: page, loading: model.loading)
                .listRowBackground(Color.clear)
            if let today = page.today {
                NavigationLink {
                    HoursView(week: page.week)
                } label: {
                    Label {
                        VStack(alignment: .leading) {
                            Text(t("watch.place.hours"))
                            Text(verbatim: today)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "clock")
                    }
                }
                .accessibilityElement(children: .combine)
            }
            if let phone = page.phone, let url = URL(string: "tel:" + phone.filter { $0.isNumber || $0 == "+" }) {
                Button {
                    WKApplication.shared().openSystemURL(url)
                } label: {
                    Label {
                        VStack(alignment: .leading) {
                            Text(t("watch.place.call"))
                            Text(verbatim: phone)
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                    } icon: {
                        Image(systemName: "phone.fill")
                    }
                }
                .accessibilityElement(children: .combine)
            }
            if let address = page.address {
                Label(address, systemImage: "mappin.and.ellipse")
                    .font(.footnote)
                    .accessibilityElement(children: .combine)
            }
            Section {
                MapPreview(.place(model.ref.destination), size: MapPreview.rowSize)
                    .aspectRatio(MapPreview.aspectRatio, contentMode: .fit)
            }
            if model.saveFields != nil {
                NavigationLink {
                    SavePlaceView(model: model)
                } label: {
                    Label(t("general.save"), systemImage: "star")
                }
            }
        }
        .toolbar {
            ToolbarItem(placement: .bottomBar) {
                Button {
                    router.path.append(.route(model.ref.destination, subtitle: page.address ?? model.ref.subtitle))
                } label: {
                    Label(t("directions.title"), systemImage: "arrow.triangle.turn.up.right.diamond.fill")
                }
                .buttonStyle(.glassProminent)
                .handGestureShortcut(.primaryAction)
            }
        }
        .task {
            if recent {
                WatchContextStore.shared.addRecent(.init(kind: .place, title: model.ref.name, subtitle: model.ref.subtitle,
                                                         coordinates: model.ref.coordinates))
            }
            await model.load(api: session.api)
        }
    }
}

/// The name, what it is with its rating, and whether it's open, read as one element.
private struct Header: View {
    let page: WatchPlacePage
    let loading: Bool

    var body: some View {
        VStack(alignment: .leading) {
            Text(verbatim: page.name)
                .font(.headline)
                .lineLimit(3)
            if let kind = page.kind {
                Text(verbatim: kind)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            if let status = page.status {
                Text(verbatim: status)
                    .font(.footnote)
                    .foregroundStyle(page.open == true ? .green : .red)
            } else if loading {
                ProgressView()
            }
        }
        .accessibilityElement(children: .combine)
    }
}

/// The week from today, each day's hours.
private struct HoursView: View {
    let week: [WatchPlacePage.Day]

    var body: some View {
        List(week, id: \.self) { day in
            VStack(alignment: .leading) {
                Text(verbatim: day.day)
                    .font(day.today ? .headline : .body)
                Text(verbatim: day.hours)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
            .accessibilityElement(children: .combine)
        }
        .navigationTitle(t("watch.place.hours"))
    }
}

/// *Save to*: Home, Work, or a collection the user can add to. Private collections need the phone (31m).
private struct SavePlaceView: View {
    let model: PlaceModel
    @State private var contexts = WatchContextStore.shared
    @State private var session = WatchSessionStore.shared
    @State private var saving: WatchSaveTarget?
    @State private var result: Bool?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            Section {
                row(.frequent("home"), title: t("library.types.home"), symbol: "house.fill")
                row(.frequent("work"), title: t("library.types.work"), symbol: "briefcase.fill")
            }
            let collections = contexts.collections.filter(\.writable)
            if !collections.isEmpty {
                Section(t("watch.home.collections")) {
                    ForEach(collections) { collection in
                        row(.collection(id: collection.id, name: collection.name), title: collection.name, symbol: "folder.fill")
                    }
                }
            }
        }
        .navigationTitle(t("platform.share.saveTo"))
        .alert(result == true ? t("general.saved") : t("watch.offline.failed"), isPresented: Binding(
            get: { result != nil },
            set: { if !$0 { finish() } }
        )) {
            Button(t("general.done")) { finish() }
        }
    }

    private func row(_ target: WatchSaveTarget, title: String, symbol: String) -> some View {
        Button {
            saving = target
            Task {
                result = await model.save(to: target, api: session.api)
                saving = nil
            }
        } label: {
            HStack {
                Label(title, systemImage: symbol)
                if saving == target {
                    Spacer()
                    ProgressView()
                        .frame(width: 20)
                }
            }
        }
        .disabled(saving != nil)
    }

    private func finish() {
        let saved = result == true
        result = nil
        if saved { dismiss() }
    }
}
