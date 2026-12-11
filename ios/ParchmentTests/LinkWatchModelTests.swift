import Foundation
import Testing
@testable import Parchment
@testable import ParchmentKit

@MainActor
struct LinkWatchModelTests {
    private static let watch = #"{"platform":"watchos","model":"Watch7,1","createdAt":"2026-12-11T12:00:00.000Z"}"#

    private func model(code: String? = "ABCDEF", answering reply: @escaping (URLRequest) -> StubServer.Reply)
        -> (LinkWatchModel, StubServer.Stub) {
        let (api, stub) = StubServer.client(answering: reply)
        return (LinkWatchModel(code: code, service: DeviceCodeService(api: api)), stub)
    }

    @Test(arguments: [("abc-def", "ABCDEF"), (" ab c d e f g", "ABCDEF"), ("x1", "X1"), ("", "")])
    func normalizesTheCodeAsTheServerDoes(typed: String, code: String) {
        #expect(LinkWatchModel.normalize(typed) == code)
    }

    @Test func showsTheWatchAskingForTheCode() async {
        let (model, stub) = model { _ in .init(json: Self.watch) }
        await model.lookUp()
        #expect(model.phase == .confirming(DeviceCodeRequest(platform: .watchos, model: "Watch7,1")))
        #expect(stub.requests.map { $0.url!.path() } == ["/auth/device-codes/ABCDEF"])
    }

    @Test func waitsForTheWholeCode() async {
        let (model, stub) = model(code: "ABC") { _ in .init(json: Self.watch) }
        await model.lookUp()
        #expect(model.phase == .entering)
        #expect(stub.requests.isEmpty)
    }

    @Test(arguments: [(404, LinkWatchModel.Failure.invalid), (429, .tooMany), (500, .invalid)])
    func explainsAFailedLookUp(status: Int, failure: LinkWatchModel.Failure) async {
        let (model, _) = model { _ in .init(status: status, json: #"{"message":"No"}"#) }
        await model.lookUp()
        #expect(model.phase == .entering)
        #expect(model.failure == failure)
        #expect(model.code == "ABCDEF")
    }

    @Test func approvingSignsTheWatchIn() async {
        let (model, stub) = model { request in
            request.httpMethod == "GET" ? .init(json: Self.watch) : .init(status: 204)
        }
        await model.lookUp()
        await model.approve()
        #expect(model.phase == .done)
        #expect(stub.requests.last.map { "\($0.httpMethod!) \($0.url!.path())" } == "POST /auth/device-codes/ABCDEF/approve")
    }

    @Test(arguments: [(404, LinkWatchModel.Failure.invalid), (429, .tooMany), (403, .failed)])
    func aFailedApprovalStartsOver(status: Int, failure: LinkWatchModel.Failure) async {
        let (model, _) = model { request in
            request.httpMethod == "GET" ? .init(json: Self.watch) : .init(status: status, json: #"{"message":"No"}"#)
        }
        await model.lookUp()
        await model.approve()
        #expect(model.phase == .entering)
        #expect(model.failure == failure)
        #expect(model.code.isEmpty)
    }

    @Test func decliningTurnsTheWatchAwayAndClearsTheCode() async {
        let (model, stub) = model { request in
            request.httpMethod == "GET" ? .init(json: Self.watch) : .init(status: 204)
        }
        await model.lookUp()
        await model.decline()
        #expect(model.phase == .entering)
        #expect(model.code.isEmpty)
        #expect(stub.requests.last.map { "\($0.httpMethod!) \($0.url!.path())" } == "POST /auth/device-codes/ABCDEF/deny")
    }
}
