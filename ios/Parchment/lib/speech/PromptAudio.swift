import Foundation

/// Turns a neural voice's raw samples into a prompt: as loud as the system voices, as WAV for `AVAudioPlayer`.
nonisolated enum PromptAudio {
    /// Kokoro peaks near −7 dBFS, Samantha near −1; prompts are raised to this peak so voices match over road noise.
    static let targetPeak: Float = 0.9
    static let maxGain: Float = 4

    static func normalized(_ samples: [Float]) -> [Float] {
        let peak = samples.reduce(0) { max($0, abs($1)) }
        guard peak > 0 else { return samples }
        let gain = min(targetPeak / peak, maxGain)
        return samples.map { $0 * gain }
    }

    /// 16-bit mono PCM WAV.
    static func wav(_ samples: [Float], sampleRate: Int) -> Data {
        var data = Data(capacity: 44 + samples.count * 2)
        func append<T: FixedWidthInteger>(_ value: T) { withUnsafeBytes(of: value.littleEndian) { data.append(contentsOf: $0) } }
        data.append(contentsOf: Array("RIFF".utf8))
        append(UInt32(36 + samples.count * 2))
        data.append(contentsOf: Array("WAVEfmt ".utf8))
        append(UInt32(16))
        append(UInt16(1))
        append(UInt16(1))
        append(UInt32(sampleRate))
        append(UInt32(sampleRate * 2))
        append(UInt16(2))
        append(UInt16(16))
        data.append(contentsOf: Array("data".utf8))
        append(UInt32(samples.count * 2))
        for sample in samples { append(Int16((max(-1, min(1, sample)) * Float(Int16.max)).rounded())) }
        return data
    }
}
