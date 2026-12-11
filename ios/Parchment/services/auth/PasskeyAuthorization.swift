import AuthenticationServices
import UIKit

enum PasskeyError: Error {
    case cancelled
    case invalidOptions
    case unsupportedCredential
}

/// Runs one passkey ceremony through `ASAuthorizationController`.
final class PasskeyAuthorization: NSObject {
    private var controller: ASAuthorizationController?
    private var continuation: CheckedContinuation<ASAuthorization, Error>?

    /// `autoFill` offers the passkey in the keyboard's suggestions for a `.username` field instead of a sheet.
    func perform(_ request: ASAuthorizationRequest, autoFill: Bool = false) async throws -> ASAuthorization {
        cancel()
        #if targetEnvironment(macCatalyst)
        // The Mac has no passkey suggestions over the keyboard; the sign-in button runs the sheet instead.
        if autoFill { throw PasskeyError.cancelled }
        #endif
        let controller = ASAuthorizationController(authorizationRequests: [request])
        controller.delegate = self
        controller.presentationContextProvider = self
        self.controller = controller
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                self.continuation = continuation
                #if targetEnvironment(macCatalyst)
                controller.performRequests()
                #else
                if autoFill {
                    controller.performAutoFillAssistedRequests()
                } else {
                    controller.performRequests()
                }
                #endif
            }
        } onCancel: {
            Task { @MainActor in self.cancel() }
        }
    }

    func cancel() {
        controller?.cancel()
        finish(.failure(PasskeyError.cancelled))
    }

    private func finish(_ result: Result<ASAuthorization, Error>) {
        controller = nil
        continuation?.resume(with: result)
        continuation = nil
    }
}

extension PasskeyAuthorization: ASAuthorizationControllerDelegate {
    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        finish(.success(authorization))
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let cancelled = (error as? ASAuthorizationError)?.code == .canceled
        finish(.failure(cancelled ? PasskeyError.cancelled : error))
    }
}

extension PasskeyAuthorization: ASAuthorizationControllerPresentationContextProviding {
    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.flatMap(\.windows).first(where: \.isKeyWindow) ?? ASPresentationAnchor()
    }
}
