// swift-tools-version: 6.2
import PackageDescription

// Xcode doesn't enable a remote package's default traits, so FluidAudio's text-to-speech is switched on here.
let package = Package(
    name: "NeuralVoices",
    platforms: [.iOS("26.0")],
    products: [.library(name: "NeuralVoices", targets: ["NeuralVoices"])],
    dependencies: [
        .package(url: "https://github.com/FluidInference/FluidAudio", revision: "5be40c5efd544dfa8dcc6feea22c8068e5a10763", traits: ["TTS", "NemoTextProcessing"]),
    ],
    targets: [.target(name: "NeuralVoices", dependencies: [.product(name: "FluidAudio", package: "FluidAudio")])]
)
