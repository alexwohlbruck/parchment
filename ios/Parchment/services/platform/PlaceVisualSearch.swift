#if canImport(VisualIntelligence)
import AppIntents
import ParchmentKit
import VisualIntelligence

/// Visual Intelligence's camera and screenshot search: the saved places what's on screen names. The framework is in
/// the device SDK only.
struct PlaceVisualSearch: IntentValueQuery {
    func values(for input: SemanticContentDescriptor) async throws -> [PlaceEntity] {
        VisualPlaceMatch.places(try await PlaceEntityQuery().suggestedEntities(), labels: input.labels)
    }
}
#endif
