import Foundation
import Observation
import ParchmentKit

/// *Use a code* (31a): shows a code, then polls until a signed-in browser or phone approves it at /link.
@Observable
final class DeviceCodeStore {
    enum State: Equatable {
        case loading
        case showing(DeviceCodeGrant)
        case expired
        case failed
    }

    private(set) var state: State = .loading

    @ObservationIgnored private let api: ApiClient
    @ObservationIgnored private var task: Task<Void, Never>?

    private struct StartBody: Encodable {
        var platform = "watchos"
        var model: String
        var deviceId: String
    }

    private struct PollBody: Encodable {
        var deviceCode: String
    }

    init(api: ApiClient = WatchSessionStore.shared.api) {
        self.api = api
    }

    func start() {
        task?.cancel()
        state = .loading
        #if DEBUG
        if LaunchFixture.name != nil {
            return state = .showing(DeviceCodeGrant(deviceCode: "fixture", userCode: "K7MQ2P", verificationUri: "https://map.parchment.app/link",
                                                    interval: 5, expiresIn: 600))
        }
        #endif
        task = Task { await run() }
    }

    func stop() {
        task?.cancel()
        task = nil
    }

    private func run() async {
        let server = WatchSessionStore.shared.server
        let hello = WatchDevice.hello
        guard let grant: DeviceCodeGrant = try? await api.post("/auth/device-codes", body: StartBody(model: hello.model, deviceId: hello.deviceId),
                                                               server: server)
        else { return state = .failed }
        state = .showing(grant)
        let deadline = Date.now.addingTimeInterval(TimeInterval(grant.expiresIn))
        var interval = grant.interval
        while !Task.isCancelled, Date.now < deadline {
            try? await Task.sleep(for: .seconds(interval))
            guard !Task.isCancelled else { return }
            let status: Int
            var issued: IssuedSession?
            do {
                issued = try await api.post("/auth/device-codes/token", body: PollBody(deviceCode: grant.deviceCode), server: server)
                status = 200
            } catch let error as ApiError {
                status = error.statusCode ?? 0
            } catch {
                status = 0
            }
            let next = DeviceCodePolling.next(status: status, interval: interval)
            interval = next.interval
            switch next.step {
            case .wait: continue
            case .approved:
                guard let issued else { return state = .failed }
                WatchSessionStore.shared.adopt(WatchSession(server: server, token: issued.token, sessionId: issued.sessionId,
                                                            expiresAt: issued.expiresAt.flatMap(ISODate.parse), deviceId: hello.deviceId))
                return
            case .expired, .denied: return state = .expired
            case .failed: continue
            }
        }
        if !Task.isCancelled { state = .expired }
    }
}
