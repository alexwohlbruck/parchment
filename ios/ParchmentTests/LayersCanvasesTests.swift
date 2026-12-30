import Foundation
import ParchmentKit
@testable import Parchment
@testable import ParchmentKit
import Testing

private let seed = Data((0..<32).map { UInt8(($0 * 37 + 11) % 256) })
private let userId = "u-fixture-0000000000000001"

private func groupTemplate(_ id: String, order: Double = 0, parent: String? = nil, installed: Bool? = nil, integration: String? = nil) -> LayerGroupTemplate {
    LayerGroupTemplate(templateId: id, name: id, description: "\(id) bundle", order: order, parentGroupId: parent, integrationId: integration,
                       installedByDefault: installed)
}

private func layerTemplate(_ id: String, order: Double = 0, group: String? = nil, installed: Bool? = nil, integration: String? = nil) -> LayerTemplate {
    LayerTemplate(templateId: id, name: id, order: order, groupId: group, integrationId: integration, installedByDefault: installed)
}

struct LayerStoreItemsTests {
    private let templates = DefaultTemplates(
        layers: [
            layerTemplate("default:bike-lanes", group: "default:cycling"), layerTemplate("default:bike-parking", group: "default:cycling-sub"),
            layerTemplate("default:daynight", order: 5, installed: false), layerTemplate("default:mapillary", integration: "mapillary"),
        ],
        groups: [
            groupTemplate("default:cycling", order: 2), groupTemplate("default:cycling-sub", parent: "default:cycling"),
            groupTemplate("default:weather", order: 1, installed: false),
        ]
    )

    private func items(_ state: [DefaultStateRow] = [], configured: [String] = []) -> [LayerStoreItems.Item] {
        LayerStoreItems.build(templates: templates, layerState: { id in state.first { $0.templateId == id && $0.type == .layer } },
                              groupState: { id in state.first { $0.templateId == id && $0.type == .group } },
                              isAvailable: LayerLibrary.integrationFilter(configured))
    }

    @Test func offersBundleRootsAndLooseLayersNotYetAddedFirst() {
        #expect(items().map(\.templateId) == ["default:weather", "default:daynight", "default:cycling"])
    }

    @Test func aBundleListsEveryLayerBelowItNamingOnlySubgroups() throws {
        let cycling = try #require(items().first { $0.templateId == "default:cycling" })
        #expect(cycling.kind == .group && cycling.added)
        #expect(cycling.layers.map(\.templateId) == ["default:bike-lanes", "default:bike-parking"])
        #expect(cycling.layers.map(\.groupName) == [nil, "default:cycling-sub"])
    }

    @Test func leavesOutWhatNeedsAMissingIntegration() {
        #expect(!items().contains { $0.templateId == "default:mapillary" })
        #expect(items(configured: ["Mapillary"]).contains { $0.templateId == "default:mapillary" })
    }

    @Test func hiddenStateMeansNotAdded() {
        let state = [DefaultStateRow(templateId: "default:cycling", type: .group, hidden: true)]
        #expect(items(state).first { $0.templateId == "default:cycling" }?.added == false)
    }

    @Test func subtreeSurvivesACycle() {
        let looped = [groupTemplate("a", parent: "b"), groupTemplate("b", parent: "a")]
        #expect(LayerStoreItems.groupSubtree("a", groups: looped, groupState: { _ in nil }) == ["a", "b"])
    }
}

struct LayerReorderTests {
    private func layer(_ id: String) -> LayerItem {
        .layer(Layer(id: id, name: id, type: "custom", showInLayerSelector: true, visible: true, order: 0, isSubLayer: false))
    }

    private func group(_ id: String) -> LayerItem {
        .group(LayerGroup(id: id, name: id, showInLayerSelector: true, visible: true, order: 0))
    }

    @Test func templatesGoToTheSidecarAndOwnRowsToOneRequest() {
        let plan = LayerReorder.plan([layer("default:a"), layer("own-1"), group("virtual:saved"), group("own-g"), group("default:g")], parentId: "own-g0")
        #expect(plan.state == [
            .init(templateId: "default:a", type: .layer, patch: ["order": .number(0), "groupId": .string("own-g0")]),
            .init(templateId: "default:g", type: .group, patch: ["order": .number(4), "parentGroupId": .string("own-g0")]),
        ])
        #expect(plan.owned.map(\.json) == [
            .object(["id": .string("own-1"), "order": .number(1), "groupId": .string("own-g0")]),
            .object(["id": .string("own-g"), "order": .number(3)]),
        ])
    }

    @Test func theTopLevelSendsANullGroup() {
        #expect(LayerReorder.plan([layer("own-1")], parentId: nil).owned.first?.json == .object(["id": .string("own-1"), "order": .number(0), "groupId": .null]))
    }

    @Test func sidecarPatchesApplyAsTheServerDoes() {
        var row = DefaultStateRow(templateId: "default:a", type: .layer, hidden: true, groupId: "g")
        DefaultLayerState.apply(["hidden": .null, "groupId": .null, "order": .number(3), "archived": .bool(true)], to: &row)
        #expect(row.hidden == nil && row.groupId == nil && row.order == 3 && row.archivedAt != nil)
        DefaultLayerState.apply(["archived": .bool(false)], to: &row)
        #expect(row.archivedAt == nil)
    }
}

struct UserLayerLibraryTests {
    private let own = UserLayer(json: .object(["id": .string("own-1"), "name": .string("Murals"), "order": .number(9), "groupId": .string("own-g"),
                                                "visible": .bool(false), "showInLayerSelector": .bool(true), "configuration": .object([:])]))!
    private let ownGroup = UserLayerGroup(json: .object(["id": .string("own-g"), "name": .string("Hiking"), "order": .number(1)]))!

    @Test func ownRowsMergeAsCustomWithTheDevicesVisibility() throws {
        let library = LayerLibrary(templates: DefaultTemplates(layers: [], groups: []), state: [], configuredIntegrations: [],
                                   layerOverrides: ["own-1": true], groupOverrides: [:], userLayers: [own], userGroups: [ownGroup])
        let layer = try #require(library.layers.first)
        #expect(layer.isCustom && layer.visible)
        #expect(library.groupLayerCounts["own-g"] == 1)
        #expect(own.fields["id"] == nil && own.fields["name"] == .string("Murals"))
    }

    @Test func anArchivedGroupStandsForWhatsInside() {
        var archivedGroup = ownGroup
        archivedGroup.row["archivedAt"] = .string("2026-12-01T00:00:00.000Z")
        let library = LayerLibrary(templates: DefaultTemplates(layers: [], groups: []), state: [], configuredIntegrations: [],
                                   layerOverrides: [:], groupOverrides: [:], userLayers: [own], userGroups: [archivedGroup])
        #expect(library.layers.isEmpty)
        #expect(library.archived.map(\.id) == ["own-g"])
    }
}

struct CanvasEnvelopeTests {
    private func canvas(_ fields: [String: JSONValue]) -> SavedCanvas {
        SavedCanvas(json: .object(["id": .string("c1"), "scheme": .string("server-key")].merging(fields) { $1 }))!
    }

    private func sealed(_ record: LibraryCrypto.Record, _ text: String) throws -> JSONValue {
        .string(try LibraryCrypto.sealRecord(record, plaintext: text, seed: seed, userId: userId, id: "c1"))
    }

    @Test func shareablePassesThroughWithAnEmptyBody() {
        let opened = CanvasEnvelope.hydrate(canvas(["name": .string("Murals"), "body": .null]), seed: nil, userId: userId)
        #expect(!opened.undecryptable && opened.metadata.name == "Murals")
        #expect(opened.body == CanvasEnvelope.emptyBody)
    }

    @Test func privateOpensBothEnvelopes() throws {
        let opened = CanvasEnvelope.hydrate(canvas([
            "scheme": .string("user-e2ee"),
            "metadataEncrypted": try sealed(.canvasMetadata, #"{"name":"Secret map","iconColor":"coral"}"#),
            "bodyEncrypted": try sealed(.canvasBody, #"{"layers":[{"id":"a"},{"id":"b"}],"annotations":[]}"#),
        ]), seed: seed, userId: userId)
        #expect(opened.metadata.name == "Secret map" && CanvasEnvelope.layerCount(opened) == 2)
        #expect(!JSONText.string(CanvasEnvelope.persistable(opened).json).contains("Secret map"))
    }

    @Test func privateWithoutTheKeysIsUndecryptable() throws {
        let row = canvas(["scheme": .string("user-e2ee"), "metadataEncrypted": try sealed(.canvasMetadata, #"{"name":"Secret"}"#)])
        #expect(CanvasEnvelope.hydrate(row, seed: nil, userId: userId).undecryptable)
        #expect(CanvasEnvelope.hydrate(row, seed: Data(repeating: 9, count: 32), userId: userId).undecryptable)
        #expect(CanvasEnvelope.icon(CanvasEnvelope.hydrate(row, seed: nil, userId: userId)).icon == "Lock")
    }

    @Test func metadataLeavesOutWhatsAbsent() {
        #expect(CanvasMetadata(name: "A", description: "", icon: "Map").plaintext == #"{"name":"A","icon":"Map"}"#)
    }
}
