import AuthenticationServices
import Foundation
import Observation
import ParchmentKit
import SwiftUI

/// `useMangroveReview` and `useCanReviewPlace`: the person's Mangrove review of a place, and the means to change it.
@MainActor @Observable
final class MangroveReviewModel {
    enum Outcome: Equatable {
        case done
        /// Waiting on a sign-in; the action runs once it succeeds.
        case needsSignIn
        case expired
        case failed
    }

    private(set) var ownReview: OwnReview?
    private(set) var saving = false
    private(set) var signingIn = false
    /// The post, update or delete waiting on the person to sign in.
    private(set) var pending: (@MainActor () async throws -> Void)?

    @ObservationIgnored private var place: Place?
    private let store = MangroveStore.shared
    private let service = MangroveReviewService.shared

    struct SessionRequired: Error {}

    var hasSession: Bool { store.activeSession != nil }
    var accountName: String? { store.session?.accountName }

    static func subject(_ place: Place) -> String? {
        guard let name = place.name?.value.nilIfEmpty, let center = place.geometry?.value.center else { return nil }
        return MangroveSubject.subject(name: name, lat: center.lat, lng: center.lng)
    }

    private static var mangrove: ConfiguredIntegration? {
        IntegrationsStore.shared.records.first { $0.integrationId == "mangrove" }
    }

    static var signerClientId: String? { mangrove?.config?["signerClientId"]?.stringValue?.nilIfEmpty }

    /// The place has a name, a centre and an OSM id, and Mangrove's signer is configured with reviews on.
    static func canReview(_ place: Place) -> Bool {
        subject(place) != nil && signerClientId != nil && place.externalIds["osm"] != nil && mangrove?.isActive("reviews") == true
    }

    func refresh(_ place: Place) async {
        self.place = place
        store.load()
        ownReview = nil
        guard Self.canReview(place), let sub = Self.subject(place), let author = store.session else { return }
        let review = try? await service.ownReview(publicKey: author.publicKey, did: author.did, sub: sub)
        if self.place?.id == place.id, Self.subject(place) == sub { ownReview = review }
    }

    func save(_ input: ReviewInput) async -> Outcome {
        guard let place, let sub = Self.subject(place) else { return .failed }
        var input = input
        input.osmId = place.externalIds["osm"]
        return await run { [service] session in
            try await service.save(session, sub: sub, input: input, existing: self.ownReview)
            await self.refresh(place)
        }
    }

    func remove() async -> Outcome {
        guard let review = ownReview else { return .done }
        return await run { [service] session in
            try await service.delete(session, signature: review.signature)
            self.ownReview = nil
        }
    }

    /// Runs a signed action, holding it for a sign-in when there's no session or the signer has expired it.
    private func run(_ action: @escaping @MainActor (MangroveSession) async throws -> Void) async -> Outcome {
        let attempt: @MainActor () async throws -> Void = { [weak self] in
            guard let self else { return }
            guard let session = self.store.activeSession else { throw SessionRequired() }
            self.saving = true
            defer { self.saving = false }
            do {
                try await action(session)
            } catch let error as MangroveReviewService.RefusedError where error.status == 401 {
                self.store.expire()
                throw SessionRequired()
            }
        }
        guard hasSession else {
            pending = attempt
            return .needsSignIn
        }
        do {
            try await attempt()
            return .done
        } catch is SessionRequired {
            pending = attempt
            return .expired
        } catch {
            return .failed
        }
    }

    /// Signs in through the signer in an authentication browser, then runs the held action. Nil when cancelled.
    func signIn(_ provider: MangroveProvider, session web: WebAuthenticationSession) async -> Outcome? {
        guard let clientId = Self.signerClientId else { return .failed }
        let state = UUID().uuidString
        signingIn = true
        defer { signingIn = false }
        do {
            let callback = try await web.authenticate(
                using: MangroveReviewService.loginURL(clientId: clientId, provider: provider, state: state),
                callback: .https(host: MangroveReviewService.callbackHost, path: MangroveReviewService.callbackPath),
                preferredBrowserSession: nil, additionalHeaderFields: [:])
            guard let result = MangroveReviewService.parseCallback(callback), result.state == state else { return .failed }
            store.set(try await service.session(token: result.token, reviewerId: result.reviewerId, did: result.did))
        } catch let error as ASWebAuthenticationSessionError where error.code == .canceledLogin {
            return nil
        } catch {
            return .failed
        }
        if let place { await refresh(place) }
        guard let action = pending else { return .done }
        pending = nil
        do {
            try await action()
            return .done
        } catch {
            return .failed
        }
    }

    func cancelPending() {
        pending = nil
    }
}
