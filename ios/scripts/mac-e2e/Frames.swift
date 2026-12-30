import CoreMedia
import CoreVideo
import Foundation
import ScreenCaptureKit

/// Streams one window's own pixels (covered or not, never the screen) and reports when they first change after a moment:
/// the first frame that shows a press's feedback.
final class FrameWatch: NSObject, SCStreamOutput, @unchecked Sendable {
    private var stream: SCStream?
    private let queue = DispatchQueue(label: "frames")
    private let lock = NSLock()
    private var baseline: [UInt8]?
    private var armedAt: Date?
    private var changedAt: Date?
    private var latest: [UInt8]?
    /// Every frame after `arm()`: its time and how many sampled pixels differ from the baseline.
    private(set) var timeline: [(Date, Int)] = []

    /// The window's frames, sampled to a coarse grid so a comparison is cheap. Nil without Screen Recording access.
    static func start(pid: pid_t) -> FrameWatch? {
        let watch = FrameWatch()
        let ready = DispatchSemaphore(value: 0)
        Task {
            defer { ready.signal() }
            guard let content = try? await SCShareableContent.excludingDesktopWindows(false, onScreenWindowsOnly: false),
                  let window = content.windows.filter({ $0.owningApplication?.processID == pid && $0.windowLayer == 0 && $0.frame.height > 300 })
                    .max(by: { $0.frame.height < $1.frame.height })
            else { return }
            let config = SCStreamConfiguration()
            config.width = Int(window.frame.width / 4)
            config.height = Int(window.frame.height / 4)
            config.minimumFrameInterval = CMTime(value: 1, timescale: 120)
            config.pixelFormat = kCVPixelFormatType_32BGRA
            config.showsCursor = false
            config.queueDepth = 3
            let stream = SCStream(filter: SCContentFilter(desktopIndependentWindow: window), configuration: config, delegate: nil)
            try? stream.addStreamOutput(watch, type: .screen, sampleHandlerQueue: watch.queue)
            do { try await stream.startCapture() } catch { return }
            watch.stream = stream
        }
        ready.wait()
        return watch.stream == nil ? nil : watch
    }

    /// The current picture becomes the one to compare against.
    func arm() {
        usleep(60_000)
        lock.lock()
        baseline = latest
        armedAt = Date()
        timeline = []
        changedAt = nil
        lock.unlock()
    }

    func waitForChange(timeout: TimeInterval) -> Date? {
        let end = Date().addingTimeInterval(timeout)
        while Date() < end {
            lock.lock()
            let changed = changedAt
            lock.unlock()
            if let changed { return changed }
            usleep(2_000)
        }
        return nil
    }

    func stop() {
        let stream = stream
        let done = DispatchSemaphore(value: 0)
        Task { try? await stream?.stopCapture(); done.signal() }
        done.wait()
    }

    func stream(_ stream: SCStream, didOutputSampleBuffer buffer: CMSampleBuffer, of type: SCStreamOutputType) {
        guard type == .screen, let pixels = Self.pixels(buffer) else { return }
        lock.lock()
        defer { lock.unlock() }
        latest = pixels
        guard armedAt != nil, let baseline, baseline.count == pixels.count else { return }
        var differing = 0
        for index in stride(from: 0, to: pixels.count, by: 4) where abs(Int(pixels[index + 1]) - Int(baseline[index + 1])) > 8 {
            differing += 1
        }
        timeline.append((Date(), differing))
        guard changedAt == nil else { return }
        // A few pixels move on their own (a pulsing badge, the cursor-free caret); a press changes more.
        if differing > 40 { changedAt = Date() }
    }

    private static func pixels(_ buffer: CMSampleBuffer) -> [UInt8]? {
        guard let attachments = CMSampleBufferGetSampleAttachmentsArray(buffer, createIfNecessary: false) as? [[SCStreamFrameInfo: Any]],
              let raw = attachments.first?[.status] as? Int, SCFrameStatus(rawValue: raw) == .complete,
              let image = CMSampleBufferGetImageBuffer(buffer)
        else { return nil }
        CVPixelBufferLockBaseAddress(image, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(image, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddress(image) else { return nil }
        let rowBytes = CVPixelBufferGetBytesPerRow(image), height = CVPixelBufferGetHeight(image), width = CVPixelBufferGetWidth(image)
        var out = [UInt8](repeating: 0, count: width * height * 4)
        for row in 0..<height {
            memcpy(&out[row * width * 4], base.advanced(by: row * rowBytes), width * 4)
        }
        return out
    }
}
