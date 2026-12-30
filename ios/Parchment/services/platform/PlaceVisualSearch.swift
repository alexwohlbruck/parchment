#if canImport(VisualIntelligence) && !targetEnvironment(macCatalyst)
import AppIntents
import ParchmentKit
import VisualIntelligence

/// Visual Intelligence's camera and screenshot search: the saved places what's on screen names. The framework is in
/// the iPhone and iPad device SDKs only.
struct PlaceVisualSearch: IntentValueQuery {
    func values(for input: SemanticContentDescriptor) async throws -> [PlaceEntity] {
        VisualPlaceMatch.places(try await PlaceEntityQuery().suggestedEntities(), labels: input.labels)
    }
}
#endif
