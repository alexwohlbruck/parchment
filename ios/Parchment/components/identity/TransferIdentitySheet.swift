import AVFoundation
import CoreImage.CIFilterBuiltins
import LocalAuthentication
import ParchmentKit
import SwiftUI
#if !targetEnvironment(macCatalyst)
import VisionKit
#endif

/// `TransferIdentityDialog.vue`: hands the seed to a new device. The new device shows a QR with a one-off key; this one
/// scans it, confirms it's the owner, and seals the seed to that key. Both show the same 6-digit code to compare.
struct TransferIdentitySheet: View {
    enum Start: String, Identifiable {
        case choose, receive
        var id: String { rawValue }
    }

    let start: Start

    private enum Stage: Equatable {
        case choose
        case preparing
        case qr(TransferQR)
        case verify(code: String)
        case unsealing
        case received
        case scanning
        case sealing
        case sent(code: String)
        case failed(String)
    }

    @Environment(\.dismiss) private var dismiss
    @State private var stage = Stage.choose
    @State private var receiverPrivateKey: Data?
    @State private var sessionId: String?
    @State private var payload: DeviceTransfer.Payload?
    @State private var waiting: Task<Void, Never>?
    @State private var brightness: CGFloat?

    private let identity = IdentityStore.shared
    private let service = DeviceTransferService()

    var body: some View {
        NavigationStack {
            content
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    BarItem(placement: .cancellationAction) {
                        Button("general.cancel", systemImage: "xmark") { dismiss() }
                    }
                }
        }
        .sheetDetents([.large])
        .interactiveDismissDisabled(stage == .unsealing || stage == .sealing)
        .onAppear { if start == .receive { receive() } }
        .onDisappear(perform: cleanUp)
        .onChange(of: stage) { _, stage in setBrightness(full: { if case .qr = stage { true } else { false } }()) }
    }

    @ViewBuilder
    private var content: some View {
        switch stage {
        case .choose: chooser
        case .preparing: waitingStep(title: "settings.identity.transferDevice.choose.title", message: "settings.identity.transferDevice.receive.preparing")
        case .qr(let qr): qrStep(qr)
        case .verify(let code): verifyStep(code)
        case .unsealing: waitingStep(title: "settings.identity.transferDevice.receive.verifyTitle", message: "settings.identity.transferDevice.receive.unsealing")
        case .received:
            StepLayout {
                Label("settings.identity.transferDevice.receive.doneMessage", systemImage: "checkmark.circle.fill")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(.green)
            } actions: { EmptyView() }
        case .scanning: scanStep
        case .sealing: waitingStep(title: "settings.identity.transferDevice.send.title", message: "settings.identity.transferDevice.send.sealing")
        case .sent(let code):
            StepLayout {
                StepTitle(title: "settings.identity.transferDevice.send.verifyTitle", description: "settings.identity.transferDevice.send.verifyDescription")
                CodeView(code: code)
            } actions: {
                PrimaryButton(title: "general.done") { dismiss() }
            }
        case .failed(let message): failedStep(message)
        }
    }

    // MARK: steps

    private var chooser: some View {
        GroupedForm {
            Section {
                if identity.readableSeed != nil, QRScanner.isSupported {
                    choice("settings.identity.transferDevice.choose.currentDeviceLabel", "settings.identity.transferDevice.choose.currentDeviceHint",
                           systemImage: "camera") { send() }
                }
                choice("settings.identity.transferDevice.choose.newDeviceLabel", "settings.identity.transferDevice.choose.newDeviceHint",
                       systemImage: "qrcode") { receive() }
            } header: {
                Text("settings.identity.transferDevice.choose.description")
                    .font(.subheadline)
                    .textCase(nil)
                    .padding(.bottom, 4)
            }
        }
        .navigationTitle("settings.identity.transferDevice.choose.title")
        .navigationBarTitleDisplayMode(.large)
    }

    private func choice(_ title: LocalizedStringKey, _ hint: LocalizedStringKey, systemImage: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).foregroundStyle(.primary)
                    Text(hint).font(.footnote).foregroundStyle(.secondary)
                }
            } icon: {
                Image(systemName: systemImage).foregroundStyle(Theme.primary)
            }
        }
        .tint(.primary)
        .frame(minHeight: 44)
    }

    private func waitingStep(title: LocalizedStringKey, message: LocalizedStringKey) -> some View {
        StepLayout {
            Text(title).font(.title2.bold())
            HStack(spacing: 12) {
                ProgressView()
                Text(message).foregroundStyle(.secondary)
            }
        } actions: { EmptyView() }
    }

    private func qrStep(_ qr: TransferQR) -> some View {
        StepLayout {
            StepTitle(title: "settings.identity.transferDevice.receive.title", description: "settings.identity.transferDevice.receive.description")
            QRCodeImage(text: qr.text)
                .frame(maxWidth: 280)
                .frame(maxWidth: .infinity)
                .accessibilityLabel(Text("settings.identity.transferDevice.receive.qrAlt"))
            HStack(spacing: 10) {
                ProgressView()
                Text("settings.identity.transferDevice.receive.waiting").foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity)
        } actions: { EmptyView() }
    }

    private func verifyStep(_ code: String) -> some View {
        StepLayout {
            StepTitle(title: "settings.identity.transferDevice.receive.verifyTitle", description: "settings.identity.transferDevice.receive.verifyDescription")
            CodeView(code: code)
        } actions: {
            PrimaryButton(title: "settings.identity.transferDevice.receive.codesMatchAction", action: unseal)
        }
    }

    @ViewBuilder
    private var scanStep: some View {
        StepLayout {
            StepTitle(title: "settings.identity.transferDevice.send.title", description: "settings.identity.transferDevice.send.description")
            QRScanner { text in scanned(text) }
                .aspectRatio(1, contentMode: .fit)
                .clipShape(.rect(cornerRadius: 20, style: .continuous))
                .overlay(alignment: .bottom) {
                    Text("settings.identity.transferDevice.send.viewfinderHint")
                        .font(.footnote)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 6)
                        .background(.regularMaterial, in: .capsule)
                        .padding(12)
                }
        } actions: { EmptyView() }
    }

    private func failedStep(_ message: String) -> some View {
        StepLayout {
            Label {
                Text(verbatim: message)
            } icon: {
                Image(systemName: "exclamationmark.triangle.fill").foregroundStyle(.orange)
            }
        } actions: {
            if message == String(localized: "settings.identity.transferDevice.errors.cameraAccess") {
                PrimaryButton(title: "guidance.background.openSettings") {
                    if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
                }
            }
        }
    }

    // MARK: receiving (the new device)

    private func receive() {
        guard let server = AccountScope.shared.current?.server else { return }
        stage = .preparing
        let privateKey = SystemRandom().bytes(32)
        receiverPrivateKey = privateKey
        waiting = Task {
            do {
                let receiverPub = try FriendEncryption.publicKey(encryptionPrivateKey: privateKey)
                let id = try await service.start(receiverPub: receiverPub.base64EncodedString(), server: server)
                sessionId = id
                stage = .qr(TransferQR(sessionId: id, receiverPub: receiverPub.base64EncodedString()))
                let deadline = Date.now.addingTimeInterval(60)
                while !Task.isCancelled {
                    if let uploaded = try await service.poll(id, server: server) {
                        payload = uploaded
                        guard let sender = Data(base64Encoded: uploaded.senderEphemeralPub) else { throw DeviceTransfer.Failure.badSignature }
                        stage = .verify(code: DeviceTransfer.sas(receiverPublicKey: receiverPub, senderPublicKey: sender, sessionId: id))
                        return
                    }
                    guard Date.now < deadline else {
                        return fail("settings.identity.transferDevice.errors.sessionExpired")
                    }
                    try await Task.sleep(for: .seconds(2))
                }
            } catch is CancellationError {
            } catch {
                if sessionId == nil { fail("settings.identity.transferDevice.errors.sessionStart") } else { fail("settings.identity.transferDevice.errors.polling") }
            }
        }
    }

    /// Checks the sender's signature with the server's identity key, opens the seed, and keeps it only when it derives
    /// that same identity.
    private func unseal() {
        guard let server = AccountScope.shared.current?.server, let payload, let receiverPrivateKey, let sessionId else {
            return fail("settings.identity.transferDevice.errors.missingState")
        }
        stage = .unsealing
        Task {
            do {
                let current = try await IdentityService().identity(server: server)
                guard let signingKey = current.signingKey, let identityKey = Data(base64Encoded: signingKey) else {
                    return fail("settings.identity.transferDevice.errors.noServerIdentity")
                }
                let seed = try DeviceTransfer.open(payload, receiverPrivateKey: receiverPrivateKey, sessionId: sessionId, identityPublicKey: identityKey)
                guard try KeyDerivation.keys(seed: seed).signingPublicKeyBase64 == signingKey else {
                    return fail("settings.identity.transferDevice.errors.seedMismatch")
                }
                try await identity.adoptSeed(seed)
                self.sessionId = nil
                stage = .received
                try? await Task.sleep(for: .seconds(1.5))
                dismiss()
            } catch {
                fail("settings.identity.transferDevice.errors.openFailed")
            }
        }
    }

    // MARK: sending (this device)

    private func send() {
        guard identity.readableSeed != nil else { return fail("settings.identity.transferDevice.errors.noSeed") }
        Task {
            switch AVCaptureDevice.authorizationStatus(for: .video) {
            case .authorized: break
            case .notDetermined:
                guard await AVCaptureDevice.requestAccess(for: .video) else { return fail("settings.identity.transferDevice.errors.cameraAccess") }
            default:
                return fail("settings.identity.transferDevice.errors.cameraAccess")
            }
            guard QRScanner.isReady else {
                return stage = .failed(t("settings.identity.transferDevice.errors.cameraUnavailable", ["message": "DataScanner"]))
            }
            stage = .scanning
        }
    }

    private func scanned(_ text: String) {
        guard stage == .scanning else { return }
        let qr: TransferQR
        do {
            qr = try TransferQR.parse(text)
        } catch .invalid {
            return fail("settings.identity.transferDevice.errors.invalidQr")
        } catch {
            return fail("settings.identity.transferDevice.errors.missingQrData")
        }
        stage = .sealing
        Task {
            guard await confirmOwner() else { return stage = .scanning }
            await seal(qr)
        }
    }

    /// The web leaves this to the session; here the device's owner confirms with Face ID, Touch ID or the passcode.
    private func confirmOwner() async -> Bool {
        let context = LAContext()
        let reason = String(localized: "settings.identity.transferDevice.choose.currentDeviceHint")
        return (try? await context.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: reason)) ?? false
    }

    private func seal(_ qr: TransferQR) async {
        guard let server = AccountScope.shared.current?.server, let seed = identity.readableSeed, let keys = identity.keys,
              let receiverPub = Data(base64Encoded: qr.receiverPub)
        else { return fail("settings.identity.transferDevice.errors.noSeed") }
        do {
            let senderPrivate = SystemRandom().bytes(32)
            let sealed = try DeviceTransfer.seal(seed: seed, senderPrivateKey: senderPrivate, receiverPublicKey: receiverPub, sessionId: qr.sessionId,
                                                 identitySigningKey: keys.signingPrivateKey)
            try await service.upload(sealed, sessionId: qr.sessionId, server: server)
            let senderPub = try FriendEncryption.publicKey(encryptionPrivateKey: senderPrivate)
            stage = .sent(code: DeviceTransfer.sas(receiverPublicKey: receiverPub, senderPublicKey: senderPub, sessionId: qr.sessionId))
        } catch {
            let base = String(localized: "settings.identity.transferDevice.errors.sealUploadFailed")
            stage = .failed([base, (error as? ApiError)?.message].compactMap { $0 }.joined(separator: ": "))
        }
    }

    // MARK: helpers

    private func fail(_ key: String) {
        stage = .failed(String(localized: String.LocalizationValue(key)))
    }

    private func cleanUp() {
        waiting?.cancel()
        setBrightness(full: false)
        if let sessionId, let server = AccountScope.shared.current?.server { service.cancel(sessionId, server: server) }
    }

    private func setBrightness(full: Bool) {
        guard let screen = (UIApplication.shared.connectedScenes.first as? UIWindowScene)?.screen else { return }
        if full, brightness == nil {
            brightness = screen.brightness
            screen.brightness = 1
            UIApplication.shared.isIdleTimerDisabled = true
        } else if !full, let previous = brightness {
            screen.brightness = previous
            brightness = nil
            UIApplication.shared.isIdleTimerDisabled = false
        }
    }
}

/// The 6-digit code, large, in two groups of three.
private struct CodeView: View {
    let code: String

    var body: some View {
        Text(verbatim: "\(code.prefix(3)) \(code.suffix(3))")
            .font(.system(.largeTitle, design: .monospaced).weight(.semibold))
            .frame(maxWidth: .infinity)
            .padding(.vertical, 12)
            .accessibilityLabel(Text(verbatim: code.map(String.init).joined(separator: " ")))
    }
}

/// A QR code at error correction M, scaled without smoothing.
private struct QRCodeImage: View {
    let text: String

    var body: some View {
        if let image = Self.render(text) {
            Image(uiImage: image)
                .interpolation(.none)
                .resizable()
                .scaledToFit()
                .padding(16)
                .background(.white, in: .rect(cornerRadius: 16, style: .continuous))
        }
    }

    private static func render(_ text: String) -> UIImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(text.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage, let cgImage = CIContext().createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cgImage)
    }
}

#if targetEnvironment(macCatalyst)
/// VisionKit's scanner isn't on the Mac, so a Mac only receives a seed.
private struct QRScanner: View {
    static let isSupported = false
    static let isReady = false
    let onScan: (String) -> Void

    var body: some View { EmptyView() }
}
#else
/// VisionKit's scanner for QR codes, reporting the first payload it reads.
private struct QRScanner: UIViewControllerRepresentable {
    static var isSupported: Bool { DataScannerViewController.isSupported }
    static var isReady: Bool { isSupported && DataScannerViewController.isAvailable }
    let onScan: (String) -> Void

    func makeUIViewController(context: Context) -> DataScannerViewController {
        let scanner = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.qr])], qualityLevel: .balanced,
                                                isHighlightingEnabled: true)
        scanner.delegate = context.coordinator
        try? scanner.startScanning()
        return scanner
    }

    func updateUIViewController(_ scanner: DataScannerViewController, context: Context) {}

    static func dismantleUIViewController(_ scanner: DataScannerViewController, coordinator: Coordinator) {
        scanner.stopScanning()
    }

    func makeCoordinator() -> Coordinator { Coordinator(onScan: onScan) }

    final class Coordinator: NSObject, DataScannerViewControllerDelegate {
        let onScan: (String) -> Void

        init(onScan: @escaping (String) -> Void) {
            self.onScan = onScan
        }

        func dataScanner(_ scanner: DataScannerViewController, didAdd items: [RecognizedItem], allItems: [RecognizedItem]) {
            for case .barcode(let barcode) in items {
                if let text = barcode.payloadStringValue { onScan(text) }
                return
            }
        }
    }
}
#endif
