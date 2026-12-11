import Testing
@testable import Parchment

/// `voice-filters.test.ts`.
struct VoiceFiltersTests {
    @Test func regionsComeFromTheLanguagesVoices() {
        #expect(VoiceFilters.regions(["en-US", "en-GB", "es-ES", "en-US", "en"], language: "en") == ["US", "GB"])
        #expect(VoiceFilters.region("en-gb") == "GB")
        #expect(VoiceFilters.region("en") == nil)
    }

    @Test func gendersAreDistinctAndSorted() {
        #expect(VoiceFilters.genders(["male", nil, "female", "male"]) == ["female", "male"])
    }

    @Test func filtersNarrowByRegionAndGender() {
        #expect(VoiceFilters.matches(language: "en-GB", gender: "female", region: nil, wantedGender: nil))
        #expect(VoiceFilters.matches(language: "en-GB", gender: "female", region: "GB", wantedGender: "female"))
        #expect(!VoiceFilters.matches(language: "en-US", gender: "female", region: "GB", wantedGender: nil))
        #expect(!VoiceFilters.matches(language: "en-GB", gender: nil, region: nil, wantedGender: "male"))
    }
}
