import Foundation
@testable import Parchment
@testable import ParchmentKit
import Testing

struct NetworkErrorKindTests {
    @Test(arguments: [
        (URLError.Code.notConnectedToInternet, false, NetworkErrorKind.offline),
        (.networkConnectionLost, false, .offline),
        (.dataNotAllowed, false, .offline),
        (.notConnectedToInternet, true, .unreachable),
        (.networkConnectionLost, true, .unreachable),
        (.cannotConnectToHost, true, .unreachable),
        (.cannotFindHost, true, .unreachable),
        (.dnsLookupFailed, true, .unreachable),
        (.timedOut, true, .timeout),
        (.cancelled, true, .cancelled),
        (.badURL, true, .unknown),
    ])
    func mapsTransportErrors(code: URLError.Code, pathSatisfied: Bool, kind: NetworkErrorKind) {
        #expect(NetworkErrorKind.classify(URLError(code), pathSatisfied: pathSatisfied) == kind)
    }

    @Test func mapsStatusesAndCancellation() {
        #expect(ApiError.status(404, message: nil).networkErrorKind == .client)
        #expect(ApiError.status(503, message: nil).networkErrorKind == .server)
        #expect(ApiError.offline.networkErrorKind == .offline)
        #expect(CancellationError().networkErrorKind == .cancelled)
        #expect(DecodingError.dataCorrupted(.init(codingPath: [], debugDescription: "")).networkErrorKind == .unknown)
    }

    @Test func onlyNetworkKindsAreRetriable() {
        let retriable = [NetworkErrorKind.offline, .unreachable, .timeout].filter { $0.isRetriable }
        let final = [NetworkErrorKind.client, .server, .cancelled, .unknown].filter { $0.isRetriable }
        #expect(retriable.count == 3)
        #expect(final.isEmpty)
    }
}

@MainActor
struct ConnectivityTests {
    @Test func statusComesFromThePathAndTheServer() {
        #expect(ConnectivityStatus(pathSatisfied: false, serverReachable: true) == .offline)
        #expect(ConnectivityStatus(pathSatisfied: true, serverReachable: false) == .reconnecting)
        #expect(ConnectivityStatus(pathSatisfied: true, serverReachable: true) == .online)
        #expect(ConnectivityStatus.reconnecting.isOffline)
    }

    @Test func probeBacksOffToThirtySeconds() {
        #expect((0..<5).map(ConnectivityProbe.delay) == [5, 10, 20, 30, 30])
    }

    @Test func reconnectedFiresOncePerRecovery() {
        let service = ConnectivityService(sleep: { _ in try await Task.sleep(for: .seconds(3600)) })
        var fired = 0
        service.onReconnected { fired += 1 }

        service.setPath(satisfied: false)
        service.setPath(satisfied: false)
        #expect(service.status == .offline)
        service.reportReachable()
        #expect(fired == 1)

        service.reportUnreachable()
        #expect(service.status == .reconnecting)
        service.reportUnreachable()
        service.reportReachable()
        service.reportReachable()
        #expect(fired == 2)
    }

    @Test func theProbeRetriesUntilTheServerAnswers() async {
        var delays: [TimeInterval] = []
        var answers = [false, false, true]
        let service = ConnectivityService(sleep: { delays.append($0) })
        service.probe = { answers.removeFirst() }
        service.reportUnreachable()
        await settle(100)
        #expect(delays == [5, 10, 20])
        #expect(service.status == .online)
    }

    @Test func theProbeWaitsForAPath() async {
        var probes = 0
        let service = ConnectivityService(sleep: { _ in })
        service.probe = { probes += 1; return false }
        service.setPath(satisfied: false)
        service.reportUnreachable()
        await settle()
        #expect(probes == 0)
    }

    @Test func readsAreHeldBackWhileOffline() async {
        let (api, stub) = StubServer.client { _ in .init(json: "{}") }
        let service = ConnectivityService(sleep: { _ in try await Task.sleep(for: .seconds(3600)) })
        api.reachability = service
        service.setPath(satisfied: false)

        await #expect(throws: ApiError.offline) { try await api.get("x") as JSONValue }
        _ = try? await api.get("x", allowOffline: true) as JSONValue
        _ = try? await api.post("y")
        #expect(stub.requests.map { $0.httpMethod } == ["GET", "POST"])
    }

    @Test func anyResponseReportsTheServerReachable() async {
        let (api, _) = StubServer.client { _ in .init(status: 500) }
        let service = ConnectivityService(sleep: { _ in try await Task.sleep(for: .seconds(3600)) })
        api.reachability = service
        service.reportUnreachable()
        _ = try? await api.post("y")
        #expect(service.status == .online)
    }
}
