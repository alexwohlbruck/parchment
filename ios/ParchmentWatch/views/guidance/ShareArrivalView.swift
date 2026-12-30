import ParchmentKit
import SwiftUI

/// The trip page's Share arrival row (31o): a button that picks friends, then who is hearing about the trip.
struct ShareArrivalRow: View {
    let state: WatchGuidanceState
    @State private var relay = ArrivalRelay.shared
    @State private var choosing = false

    var body: some View {
        if let trip = relay.trip, trip.state == .onTheWay {
            VStack(alignment: .leading) {
                Label(t("watch.guidance.sharingArrival", ["names": names(trip.handles)]), systemImage: "person.2.wave.2.fill")
                if relay.isQueued {
                    Text(t("watch.guidance.arrivalQueued"))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .accessibilityElement(children: .combine)
        } else if !relay.friends.isEmpty {
            Button {
                choosing = true
            } label: {
                Label(t("watch.guidance.shareArrival"), systemImage: "person.2.wave.2")
            }
            .sheet(isPresented: $choosing) {
                ShareArrivalSheet(state: state)
            }
            #if DEBUG
            .task {
                guard let typed = LaunchFixture.typed("share-arrival") else { return }
                await relay.share(with: typed.split(separator: ",").map(String.init), state: state)
            }
            #endif
        }
    }

    private func names(_ handles: [String]) -> String {
        let named = Dictionary(relay.friends.map { (Handle.canonical($0.handle), $0.name) }, uniquingKeysWith: { first, _ in first })
        return ListFormatter.localizedString(byJoining: handles.map { named[Handle.canonical($0)] ?? Handle.alias(of: $0) })
    }
}

/// Which friends hear *{name} is on the way, arriving at 9:14*. A lone friend comes chosen.
struct ShareArrivalSheet: View {
    let state: WatchGuidanceState
    @State private var relay = ArrivalRelay.shared
    @State private var chosen: Set<String> = []
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(relay.friends, id: \.handle) { friend in
                    Toggle(friend.name, isOn: Binding(
                        get: { chosen.contains(friend.handle) },
                        set: { on in if on { chosen.insert(friend.handle) } else { chosen.remove(friend.handle) } }
                    ))
                }
            }
            .navigationTitle(t("watch.guidance.shareArrival"))
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(t("general.share")) {
                        let handles = relay.friends.map(\.handle).filter(chosen.contains)
                        Task { await relay.share(with: handles, state: state) }
                        dismiss()
                    }
                    .disabled(chosen.isEmpty)
                }
            }
        }
        .onAppear {
            if relay.friends.count == 1, let only = relay.friends.first { chosen = [only.handle] }
        }
    }
}
