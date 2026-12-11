import Foundation
import Testing
@testable import Parchment

struct PromptAudioTests {
    @Test func quietPromptsAreRaisedToTheTargetPeak() {
        let raised = PromptAudio.normalized([0.1, -0.45, 0.2])
        #expect(abs(raised.map(abs).max()! - PromptAudio.targetPeak) < 0.0001)
        #expect(abs(raised[0] - 0.2) < 0.0001)
    }

    @Test func nearSilenceIsNotBlownUpAndSilenceStaysSilent() {
        #expect(PromptAudio.normalized([0.01, -0.02]).map(abs).max()! <= 0.02 * PromptAudio.maxGain + 0.0001)
        #expect(PromptAudio.normalized([0, 0]) == [0, 0])
    }

    @Test func wavHasAHeaderAndClampedSamples() {
        let data = PromptAudio.wav([0, 1, -2], sampleRate: 24_000)
        #expect(data.count == 44 + 6)
        #expect(String(decoding: data.prefix(4), as: UTF8.self) == "RIFF")
        let bytes = [UInt8](data)
        let rate = (0..<4).reduce(UInt32(0)) { $0 | UInt32(bytes[24 + $1]) << (8 * $1) }
        #expect(rate == 24_000)
        let samples = stride(from: 44, to: bytes.count, by: 2).map { Int16(bitPattern: UInt16(bytes[$0]) | UInt16(bytes[$0 + 1]) << 8) }
        #expect(samples == [0, Int16.max, -Int16.max])
    }
}
