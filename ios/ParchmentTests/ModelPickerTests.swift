import Foundation
@testable import Parchment
import Testing

struct ModelPickerTests {
    private let models = [
        LanguageModelOption(id: "z-ai/glm-6", name: "GLM 6", provider: "Z.ai", inputPrice: 0.5, outputPrice: 2),
        LanguageModelOption(id: "anthropic/claude-haiku-5.5", name: "Claude Haiku 5.5", provider: "Anthropic", inputPrice: 1, outputPrice: 5),
        LanguageModelOption(id: "anthropic/claude-opus-5.5", name: "Claude Opus 5.5", provider: "Anthropic", inputPrice: 5, outputPrice: 25),
        LanguageModelOption(id: "openrouter/auto", name: "Auto Router", inputPrice: 0, outputPrice: 0),
        LanguageModelOption(id: "amazon/nova-3", name: "Nova 3", provider: "amazon", inputPrice: 0.2, outputPrice: 0.8),
    ]

    @Test func recommendedFirstThenLabsAlphabeticallyWithOtherLast() {
        let groups = ModelPicker.groups(models: models, selected: nil, query: "")
        #expect(groups.map(\.heading) == [.recommended, .lab("amazon"), .lab("Anthropic"), .lab("Z.ai"), .other])
        #expect(groups[0].options.map(\.id) == ModelPicker.recommended.map(\.id))
        #expect(groups[2].options.map(\.id) == ["anthropic/claude-opus-5.5"])
    }

    @Test func recommendedModelsTakeTheirLabAndPriceOnceLoaded() {
        let haiku = ModelPicker.groups(models: models, selected: nil, query: "")[0].options[1]
        #expect(haiku.provider == "Anthropic")
        #expect(haiku.inputPrice == 1)
        #expect(ModelPicker.groups(models: [], selected: nil, query: "")[0].options[0].inputPrice == nil)
    }

    @Test func aSelectedUnlistedModelJoinsTheRecommended() {
        let groups = ModelPicker.groups(models: models, selected: "z-ai/glm-6", query: "")
        #expect(groups[0].options.last?.name == "GLM 6")
        #expect(!groups.contains { $0.heading == .lab("Z.ai") })
        #expect(ModelPicker.current("custom/model", models: models)?.name == "custom/model")
        #expect(ModelPicker.current("", models: models) == nil)
    }

    @Test func searchMatchesNameIdOrLab() {
        let groups = ModelPicker.groups(models: models, selected: nil, query: "opus")
        #expect(groups.map(\.heading) == [.lab("Anthropic")])
        #expect(ModelPicker.groups(models: models, selected: nil, query: "amazon").flatMap(\.options).map(\.id) == ["amazon/nova-3"])
    }

    @Test func onlyAnUnlistedIdIsOfferedAsCustom() {
        #expect(ModelPicker.custom(" mistral/large-4 ", selected: nil, models: models) == "mistral/large-4")
        #expect(ModelPicker.custom("anthropic/claude-opus-5.5", selected: nil, models: models) == nil)
        #expect(ModelPicker.custom("mistral", selected: nil, models: models) == nil)
        #expect(ModelPicker.custom("a/b c", selected: nil, models: models) == nil)
        #expect(ModelPicker.custom("a/b", selected: "a/b", models: models) == nil)
    }
}
