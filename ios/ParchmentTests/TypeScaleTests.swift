import SwiftUI
import ParchmentKit
import Testing
@testable import Parchment

@MainActor
struct TypeScaleTests {
    @Test func keepsTheBaseSizeAtTheDefault() {
        #expect(abs(TypeScale.scaled(42, relativeTo: .largeTitle, at: .large) - 42) < 0.01)
    }

    @Test func growsWithAccessibilitySizes() {
        #expect(TypeScale.scaled(17, relativeTo: .body, at: .accessibility5) > TypeScale.scaled(17, relativeTo: .body, at: .accessibility1))
        #expect(TypeScale.scaled(17, relativeTo: .body, at: .xSmall) < 17)
    }

    @Test func stopsGrowingAtTheCap() {
        let capped = TypeScale.scaled(42, relativeTo: .largeTitle, at: .accessibility5, cap: .accessibility2)
        #expect(capped == TypeScale.scaled(42, relativeTo: .largeTitle, at: .accessibility2))
        #expect(TypeScale.scaled(42, relativeTo: .largeTitle, at: .small, cap: .accessibility2)
            == TypeScale.scaled(42, relativeTo: .largeTitle, at: .small))
    }
}
