import ParchmentKit
import SwiftUI
import UIKit

/// `FriendDetail.vue`, as Find My's person card: who they are, where they are, whether the user shares back, and
/// whether their keys can still be trusted.
struct FriendDetailView: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var removing: Friendship?
    @State private var loaded = false
    @State private var trusting = false
    @State private var request: FriendLocationRequest?
    @Environment(\.scenePhase) private var scenePhase

    private let friends = FriendsStore.shared
    private let locations = FriendLocationsStore.shared
    private let sharing = LocationSharingStore.shared
    private let pins = FriendKeyPinsStore.shared
    private let identity = IdentityStore.shared
    private let app = AppStore.shared

    private var handle: String {
        if case .friendDetail(let handle) = route { return handle }
        return ""
    }

    private var friend: Friendship? { friends.friend(handle: handle) }
    private var location: FriendLocationsStore.Entry? { locations.location(for: handle) }

    var body: some View {
        Group {
            if let friend {
                content(friend)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .pageBar(title: Text(verbatim: friend?.displayName ?? ""))
        .navigationBarTitleDisplayMode(.inline)
        .removeFriendConfirmation($removing) { router.replace(with: .lookout) }
        .task(id: handle) { await load() }
        .onChange(of: location?.location.coordinates) { old, new in
            if old == nil, let new { map.frame(.fly(new, zoom: 15)) }
        }
        .onAppear { locations.reveal(handle) }
        .onDisappear {
            request?.stop()
            locations.conceal(handle)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .active { request?.open() } else { request?.stop() }
        }
    }

    /// Requests go only to friends on this server, and only from this page (20h-c *What the viewer sees*).
    private var canRequest: Bool {
        !Handle.isRemote(handle, ourDomain: Handle.domain(of: identity.handle ?? ""))
    }

    private var isUpdating: Bool { request?.isUpdating(now: sharing.tick) ?? false }

    private func startRequests() {
        guard canRequest, request == nil else { return request?.open() ?? () }
        let model = FriendLocationRequest(handle: handle) { [locations, handle] in
            locations.location(for: handle).map { Date(timeIntervalSince1970: $0.location.timestamp / 1000) }
        }
        request = model
        #if DEBUG
        if LaunchOptions.friendsFixture {
            if LaunchOptions.requestFixture { model.installFixture() }
            return
        }
        #endif
        model.open()
    }

    private func content(_ friend: Friendship) -> some View {
        List {
            Group {
                Section { hero(friend) }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 8, trailing: 16))
                if pins.record(for: friend.friendHandle)?.status == .mismatch { keysChanged(friend) }
                if pins.isStoreUnreadable { PinsUnreadableSection() }
                if let location, !(friend.isOnRequest && isUpdating) {
                    locationSection(location, friend: friend)
                } else if friend.isOnRequest {
                    onRequestSection(friend)
                }
                Section { ShareLocationRow(friend: friend, detailed: true) }
                if sharing.locationDenied {
                    Section {
                        Button("backgroundLocation.settings.open") { sharing.openSettings() }
                    } footer: {
                        Text("friends.sharing.locationDenied")
                    }
                }
                Section {
                    NavigationLink {
                        FriendSecurityView(friend: friend)
                    } label: {
                        Label {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("friends.e2ee.title")
                                Text("friends.e2ee.description").font(.footnote).foregroundStyle(.secondary)
                            }
                        } icon: {
                            Image(systemName: "lock.shield").foregroundStyle(.green)
                        }
                    }
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 0, for: .scrollContent)
        .refreshable {
            request?.open()
            await load()
        }
        .simultaneousGesture(TapGesture().onEnded { request?.interact() })
        .onScrollPhaseChange { _, phase in if phase == .interacting { request?.interact() } }
    }

    // MARK: Hero

    private func hero(_ friend: Friendship) -> some View {
        VStack(spacing: 6) {
            RemoteAvatar(url: friend.pictureURL(server: AuthStore.shared.server), initials: friend.initials, size: 80)
            Text(verbatim: friend.displayName)
                .font(.title2.bold())
                .multilineTextAlignment(.center)
            HStack(spacing: 4) {
                Text(verbatim: friend.friendHandle)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .textSelection(.enabled)
                Button("general.copy", systemImage: "doc.on.doc") {
                    UIPasteboard.general.string = friend.friendHandle
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                }
                .labelStyle(.iconOnly)
                .font(.footnote)
                .buttonStyle(.borderless)
            }
            if isUpdating {
                updatingPill
            } else if let location {
                Button { request?.open() } label: { statusPill(location) }
                    .buttonStyle(.plain)
                if let arrival = FriendArrival.text(location.location.arrival, name: friend.displayName, now: sharing.tick) {
                    Label(arrival, systemImage: "flag.checkered")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
            }
            HStack(spacing: 10) {
                Button {
                    directions(friend)
                } label: {
                    Label("friends.detail.directions", systemImage: "arrow.triangle.turn.up.right.diamond")
                        .frame(maxWidth: .infinity)
                }
                .actionButton(.primary)
                .disabled(location == nil)
                Menu {
                    Button("friends.detail.syncKeys", systemImage: "arrow.triangle.2.circlepath") { syncKeys() }
                        .disabled(friends.isSyncingKeys)
                    Button("friends.detail.removeFriend", systemImage: "person.badge.minus", role: .destructive) { removing = friend }
                } label: {
                    Label("general.more", systemImage: "ellipsis")
                        .labelStyle(.iconOnly)
                        .frame(width: 20, height: 20)
                }
                .actionButton()
                .buttonBorderShape(.circle)
            }
            .controlSize(.large)
            .padding(.top, 10)
        }
        .frame(maxWidth: .infinity)
    }

    private var updatingPill: some View {
        HStack(spacing: 6) {
            ProgressView().controlSize(.mini)
            Text("friends.detail.updating")
        }
        .font(.footnote.weight(.medium))
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(.fill.tertiary, in: Capsule())
    }

    private func statusPill(_ entry: FriendLocationsStore.Entry) -> some View {
        let sampled = Date(timeIntervalSince1970: entry.location.timestamp / 1000)
        let stale = FriendLocation.isStale(sampled, now: sharing.tick)
        let label = t(stale ? "friends.detail.lastSeen" : "friends.detail.recentlySeen")
        return HStack(spacing: 6) {
            Circle().fill(stale ? Color.orange : Color.green).frame(width: 7, height: 7)
            Text(verbatim: "\(label) · \(TimeAgo.format(sampled, now: sharing.tick, absoluteAfterDays: .max))")
        }
        .font(.footnote.weight(.medium))
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(.fill.tertiary, in: Capsule())
    }

    // MARK: Sections

    private func keysChanged(_ friend: Friendship) -> some View {
        Section {
            Label {
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: t("friends.detail.keyChangedTitle", ["name": friend.displayName])).fontWeight(.semibold)
                    Text("friends.detail.keyChangedDescription").font(.footnote).foregroundStyle(.secondary)
                    if let number = safetyNumber(friend) {
                        Text(verbatim: number).font(.title3.monospacedDigit()).padding(.top, 4)
                    }
                }
            } icon: {
                Image(systemName: "exclamationmark.shield").foregroundStyle(.orange)
            }
            Button {
                trust(friend)
            } label: {
                Text("friends.detail.trustNewKeys").frame(maxWidth: .infinity)
            }
            .actionButton(.primary)
            .disabled(trusting)
            .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
        }
    }

    /// An on-request friend before their fix arrives: "Updating…", or that it isn't available.
    private func onRequestSection(_ friend: Friendship) -> some View {
        Section {
            if isUpdating || !(request?.answered ?? !canRequest) {
                Label {
                    Text("friends.detail.updating").foregroundStyle(.secondary)
                } icon: {
                    ProgressView().controlSize(.small)
                }
            } else {
                Label {
                    Text(verbatim: t("friends.looks.unavailable", ["name": friend.displayName])).foregroundStyle(.secondary)
                } icon: {
                    Image(systemName: "eye.slash").foregroundStyle(.secondary)
                }
            }
        } footer: {
            Text(verbatim: t("friends.looks.theyllKnow", ["name": friend.displayName]))
        }
    }

    private func locationSection(_ entry: FriendLocationsStore.Entry, friend: Friendship) -> some View {
        let data = entry.location
        return Section {
            Label {
                Text(verbatim: String(format: "%.5f, %.5f", data.lat, data.lng)).monospacedDigit().textSelection(.enabled)
            } icon: {
                Image(systemName: "mappin").foregroundStyle(.secondary)
            }
            Grid(alignment: .leading, horizontalSpacing: 16, verticalSpacing: 6) {
                ForEach(Array(LocationFacts.rows(data, units: app.unitSystem).chunked(2).enumerated()), id: \.offset) { _, pair in
                    GridRow {
                        ForEach(pair, id: \.label) { fact in
                            LabeledContent {
                                HStack(spacing: 3) {
                                    if let symbol = fact.symbol { Image(systemName: symbol) }
                                    Text(verbatim: fact.value).monospacedDigit()
                                }
                            } label: {
                                Text(verbatim: fact.label)
                            }
                            .font(.footnote)
                        }
                    }
                }
            }
            .padding(.vertical, 4)
        } footer: {
            if friend.isOnRequest { Text(verbatim: t("friends.looks.theyllKnow", ["name": friend.displayName])) }
        }
    }

    // MARK: Behaviour

    private func load() async {
        await friends.loadAll()
        if friend == nil, friends.hasLoaded { return router.replace(with: .lookout) }
        if let friend { _ = await pins.check(friend) }
        async let shares: Void = sharing.refresh()
        async let positions: Void = locations.fetch()
        _ = await (shares, positions)
        if !loaded, let point = location?.location.coordinates { map.frame(.fly(point, zoom: 15)) }
        if !loaded { startRequests() }
        loaded = true
    }

    private func safetyNumber(_ friend: Friendship) -> String? {
        guard let mine = identity.keys?.signingPublicKey, let theirs = friend.friendSigningKey.flatMap({ Data(base64Encoded: $0) }) else { return nil }
        return SafetyNumber.derive(mine, theirs)
    }

    private func directions(_ friend: Friendship) {
        guard let point = location?.location.coordinates else { return }
        var place = Place(id: "friend:\(friend.friendHandle)")
        place.name = AttributedValue(value: friend.displayName, sourceId: "friend")
        place.placeType = AttributedValue(value: "friend", sourceId: "friend")
        let store = directions
        store.directionsTo(place, at: point)
        router.push(.directions(DirectionsQuery(url: store.query)))
    }

    private func trust(_ friend: Friendship) {
        trusting = true
        Task {
            defer { trusting = false }
            do {
                try await pins.acceptKeys(friend)
                BannerStore.shared.show(t("friends.detail.keysTrusted"), systemImage: "checkmark.shield.fill")
                sharing.broadcastNow()
                await locations.fetch()
            } catch {
                BannerStore.shared.error(t("friends.detail.trustFailed"))
            }
        }
    }

    private func syncKeys() {
        Task {
            BannerStore.shared.show(t("friends.detail.syncingKeys"), systemImage: "arrow.triangle.2.circlepath")
            let ok = await friends.syncKeysAction()
            if ok { BannerStore.shared.show(t("friends.detail.keysSynced")) } else { BannerStore.shared.error(t("friends.detail.syncFailed")) }
        }
    }
}
