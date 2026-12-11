// swift-tools-version: 6.2
import PackageDescription

// Clipper2 1.5.4 (Boost Software License 1.0, see LICENSE), its engine only, behind a C interface Swift can call.
let package = Package(
    name: "Clipper2",
    platforms: [.iOS("26.0")],
    products: [.library(name: "Clipper2", targets: ["Clipper2"])],
    targets: [
        .target(
            name: "Clipper2",
            publicHeadersPath: "include",
            cxxSettings: [.headerSearchPath(".")]
        ),
    ],
    cxxLanguageStandard: .cxx17
)
