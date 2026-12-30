import ParchmentKit
import SwiftUI

/// `Lookout.vue`: friends who share their location, the invitations between them, and the user's trackers.
struct LookoutView: View {
    let route: AppRoute

    enum Tab: String, CaseIterable { case friends, devices, trackers, invitations }

    @State private var tab = Tab(rawValue: LaunchOptions.lookoutTab ?? "") ?? .friends
    @State private var adding = false
    @State private var identityFlow: RecoveryWordsSheet.Mode?
    @State private var removing: Friendship?
    /// A card too narrow for the title beside Back, Add friend, the overflow menu and Close.
    @State private var narrow = false

    private let friends = FriendsStore.shared
    private let locations = FriendLocationsStore.shared
    private let sharing = LocationSharingStore.shared
    private let pins = FriendKeyPinsStore.shared
    private let identity = IdentityStore.shared
    private let vehicles = VehiclesStore.shared
    private let devices = DevicesStore.shared
    @Environment(\.surface) private var surface

    var body: some View {
        List {
            Group {
                switch tab {
                case .friends: friendsTab
                case .devices: if friends.canReadSocial { DeviceList() }
                case .trackers: TrackerList()
                case .invitations: invitationsTab
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .listSectionSpacing(.compact)
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 8, for: .scrollContent)
        .safeAreaBar(edge: .top) { picker }
        .refreshable { await refresh() }
        .navigationTitle("lookout.title")
        .toolbar { toolbar }
        .onGeometryChange(for: Bool.self) { $0.size.width < 360 } action: { narrow = $0 }
        .declaresSheetClose()
        .sheet(isPresented: $adding) { AddFriendSheet() }
        .sheet(item: $identityFlow, onDismiss: { Task { await refresh() } }) { RecoveryWordsSheet(mode: $0) }
        .removeFriendConfirmation($removing)
        .overlay {
            if tab != .trackers, !friends.canReadSocial { upgrade }
        }
        .onChange(of: tab, initial: true) { devices.listOpen = tab == .devices }
        .onAppear { devices.listOpen = tab == .devices }
        .onDisappear { devices.listOpen = false }
        .task(id: identityReady) {
            guard identityReady, friends.canReadSocial else { return }
            await friends.loadAll()
            await locations.hydrate()
        }
    }

    // MARK: Chrome

    private var picker: some View {
        Picker("lookout.title", selection: $tab) {
            ForEach(Tab.allCases, id: \.self) { tab in
                Text(verbatim: title(tab)).tag(tab)
            }
        }
        .pickerStyle(.segmented)
        .labelsHidden()
        .padding(.horizontal, 16)
        .padding(.bottom, 8)
    }

    private func title(_ tab: Tab) -> String {
        let name = t("lookout.tabs.\(tab.rawValue)")
        guard tab == .invitations, friends.pendingIncomingCount > 0 else { return name }
        return "\(name) \(friends.pendingIncomingCount.formatted())"
    }

    @ToolbarContentBuilder private var toolbar: some ToolbarContent {
        SheetCloseItem()
        if tab == .friends, friends.canReadSocial {
            let overflow = sharing.activeCount > 0
            if !(overflow && narrow) {
                BarItem(placement: .topBarTrailing, priority: .high) { addFriend }
            }
            if overflow {
                OverflowItems {
                    if narrow { addFriend }
                    Button("friends.sharing.stopAll", systemImage: "location.slash", role: .destructive) {
                        Task { await sharing.stopAll() }
                    }
                }
            }
        }
    }

    private var addFriend: some View {
        Button("friends.addFriend", systemImage: "person.badge.plus") {
            if identityReady { adding = true } else { identityFlow = identity.status == .needsRestore ? .restore : .setup }
        }
    }

    private var upgrade: some View {
        LockedFeatureView(tier: .basic)
            .background(surface.page)
    }

    // MARK: Friends

    @ViewBuilder private var friendsTab: some View {
        if !friends.canReadSocial {
            EmptyView()
        } else if !identityReady {
            setUpState(identity.status == .needsRestore ? "friends.identity.restoreIdentityDescription" : "friends.empty.setupRequired")
        } else if friends.friends.isEmpty {
            if friends.isLoading {
                Section { ProgressView().frame(maxWidth: .infinity) }.listRowBackground(Color.clear)
            } else {
                Section {
                    ContentUnavailableView {
                        Label("friends.empty.title", systemImage: "person.2")
                    } actions: {
                        Button("friends.addFirstFriend") { adding = true }.actionButton(.primary)
                    }
                }
                .listRowBackground(Color.clear)
            }
        } else {
            if pins.isStoreUnreadable { PinsUnreadableSection() }
            if let offer = Devices.offer(devices: devices.devices, sharing: sharing.activeCount > 0, now: sharing.tick) {
                DeviceOffer(offer: offer)
            }
            ForEach(friends.friends) { friend in
                Section {
                    NavigationLink(value: AppRoute.friendDetail(handle: friend.friendHandle)) {
                        FriendRow(friend: friend, location: locations.location(for: friend.friendHandle), now: sharing.tick)
                    }
                    .contextMenu { friendActions(friend) }
                    .swipeActions(edge: .trailing) {
                        Button("friends.removeFriend", systemImage: "person.badge.minus", role: .destructive) { removing = friend }
                    }
                    ShareLocationRow(friend: friend)
                }
            }
            if sharing.activeCount > 0 {
                Section {
                    NotifyOnLookToggle()
                    Button("friends.sharing.stopAll", role: .destructive) { Task { await sharing.stopAll() } }
                } header: {
                    Text(verbatim: t("friends.sharing.activeCount", count: sharing.activeCount))
                        .textCase(nil)
                } footer: {
                    VStack(alignment: .leading, spacing: 10) {
                        BackgroundSharingLine()
                        Label {
                            VStack(alignment: .leading, spacing: 4) {
                                Text("friends.e2ee.title").fontWeight(.medium) + Text(verbatim: "\n") + Text("friends.e2ee.description")
                                if let sharedFrom = Devices.sharedFrom(DevicesStore.shared.devices, loaded: DevicesStore.shared.loaded) {
                                    Text(verbatim: sharedFrom)
                                }
                            }
                        } icon: {
                            Image(systemName: "lock.shield")
                        }
                    }
                    .padding(.top, 4)
                }
            }
            if sharing.locationDenied {
                Section {
                    Button("backgroundLocation.settings.open") { sharing.openSettings() }
                } footer: {
                    Text("friends.sharing.locationDenied")
                }
            }
        }
    }

    @ViewBuilder private func friendActions(_ friend: Friendship) -> some View {
        Button("friends.detail.syncKeys", systemImage: "arrow.triangle.2.circlepath") { syncKeys() }
        Button("friends.removeFriend", systemImage: "person.badge.minus", role: .destructive) { removing = friend }
    }

    private func setUpState(_ description: LocalizedStringKey) -> some View {
        Section {
            ContentUnavailableView {
                Label("lookout.tabs.friends", systemImage: "person.2")
                    .labelStyle(.iconOnly)
            } description: {
                Text(description)
            } actions: {
                Button(identity.status == .needsRestore ? "friends.identity.restoreIdentity" : "friends.identity.setupButton") {
                    identityFlow = identity.status == .needsRestore ? .restore : .setup
                }
                .actionButton(.primary)
            }
        }
        .listRowBackground(Color.clear)
    }

    // MARK: Invitations

    @ViewBuilder private var invitationsTab: some View {
        if !friends.canReadSocial {
            EmptyView()
        } else if !identityReady {
            Section {
                ContentUnavailableView {
                    Label("lookout.tabs.invitations", systemImage: "tray").labelStyle(.iconOnly)
                } description: {
                    Text("friends.identity.setupInvitations")
                }
            }
            .listRowBackground(Color.clear)
        } else if friends.incoming.isEmpty && friends.outgoing.isEmpty {
            if friends.isLoading {
                Section { ProgressView().frame(maxWidth: .infinity) }.listRowBackground(Color.clear)
            } else {
                Section {
                    ContentUnavailableView("friends.invitations.noPending", systemImage: "tray")
                }
                .listRowBackground(Color.clear)
            }
        } else {
            InvitationSection(direction: .incoming,
                              invitations: friends.incoming.filter { !BlocksStore.shared.isHidden(.user($0.fromHandle)) })
            InvitationSection(direction: .outgoing, invitations: friends.outgoing)
        }
    }

    // MARK: Behaviour

    private var identityReady: Bool {
        #if DEBUG
        if LaunchOptions.friendsFixture { return true }
        #endif
        return identity.status == .ready
    }

    private func refresh() async {
        guard identityReady else { return }
        async let all: Void = friends.loadAll()
        async let shares: Void = sharing.refresh()
        async let positions: Void = locations.fetch()
        async let parked: Void = vehicles.refresh()
        async let own: Void = devices.load()
        _ = await (all, shares, positions, parked, own)
    }

    private func syncKeys() {
        Task {
            BannerStore.shared.show(t("friends.detail.syncingKeys"), systemImage: "arrow.triangle.2.circlepath")
            let ok = await friends.syncKeysAction()
            if ok { BannerStore.shared.show(t("friends.detail.keysSynced")) } else { BannerStore.shared.error(t("friends.detail.syncFailed")) }
        }
    }
}

/// One direction of `FriendInvitations.vue`, its count in the header.
private struct InvitationSection: View {
    let direction: FriendInvitation.Direction
    let invitations: [FriendInvitation]

    @State private var busy: Set<String> = []
    private let friends = FriendsStore.shared

    var body: some View {
        Section {
            if invitations.isEmpty {
                Text(direction == .incoming ? "friends.invitations.noIncoming" : "friends.invitations.noOutgoing")
                    .foregroundStyle(.secondary)
            }
            ForEach(invitations) { invitation in
                HStack(spacing: 8) {
                    HandleRow(handle: invitation.otherHandle)
                    Spacer(minLength: 8)
                    if direction == .incoming {
                        ContentActionsMenu(target: .user(invitation.fromHandle),
                                           reportTitle: t("moderation.reportUser", ["name": invitation.fromHandle]))
                        Button("friends.decline", systemImage: "xmark") { act(invitation) { try await friends.reject($0) } }
                            .labelStyle(.iconOnly)
                            .actionButton()
                            .buttonBorderShape(.circle)
                        Button("friends.accept") { act(invitation) { try await friends.accept($0) } }
                            .actionButton(.primary)
                    } else {
                        Button("friends.cancel") { act(invitation) { try await friends.cancel($0) } }
                            .actionButton()
                    }
                }
                .disabled(busy.contains(invitation.id))
            }
        } header: {
            Text(verbatim: "\(t(direction == .incoming ? "friends.invitations.incoming" : "friends.invitations.outgoing")) · \(invitations.count.formatted())")
                .textCase(nil)
        }
    }

    private func act(_ invitation: FriendInvitation, _ work: @escaping (FriendInvitation) async throws -> Void) {
        busy.insert(invitation.id)
        Task {
            defer { busy.remove(invitation.id) }
            do { try await work(invitation) } catch { BannerStore.shared.error(ErrorMessage.describe(error)) }
        }
    }
}
