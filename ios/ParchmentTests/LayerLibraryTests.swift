import Foundation
import Testing
@testable import Parchment

private func state(_ templateId: String, _ type: DefaultStateRow.Kind = .group, hidden: Bool? = nil,
                   groupId: String? = nil, parentGroupId: String? = nil, archivedAt: String? = nil) -> DefaultStateRow {
    DefaultStateRow(templateId: templateId, type: type, hidden: hidden, groupId: groupId, parentGroupId: parentGroupId, archivedAt: archivedAt)
}

private func lookup(_ rows: [DefaultStateRow]) -> LayerTemplates.StateLookup {
    { id in rows.first { $0.templateId == id } }
}

private func group(_ id: String, order: Double = 0, parent: String? = nil, installed: Bool? = nil, integration: String? = nil) -> LayerGroupTemplate {
    LayerGroupTemplate(templateId: id, name: id, order: order, parentGroupId: parent, integrationId: integration, installedByDefault: installed)
}

private func template(_ id: String, order: Double = 0, group: String? = nil, installed: Bool? = nil, subLayer: Bool = false) -> LayerTemplate {
    LayerTemplate(templateId: id, name: id, order: order, groupId: group, isSubLayer: subLayer, installedByDefault: installed)
}

// The web's `layer-templates.test.ts` fixtures.
private let groups = [
    group("g:transit", order: 2),
    group("g:terrain", order: 4, installed: false),
    group("g:terrain:contours", parent: "g:terrain"),
    group("g:loom", order: 3, integration: "loom"),
]

private let layers = [
    template("l:rail", group: "g:transit"),
    template("l:hillshade", order: 1, group: "g:terrain"),
    template("l:contour-lines", order: 2, group: "g:terrain:contours"),
    template("l:traffic", order: 10),
    template("l:notes", order: 14, installed: false),
    template("l:aqi", order: 5, group: "g:terrain", subLayer: true),
]

struct LayerTemplatesTests {
    @Test func noStateRowFollowsInstalledByDefault() {
        #expect(LayerTemplates.isAdded(installedByDefault: nil, state: nil))
        #expect(!LayerTemplates.isAdded(installedByDefault: false, state: nil))
        #expect(!LayerTemplates.isAdded(installedByDefault: false, state: state("x", hidden: nil)))
    }

    @Test func hiddenIsTheUsersDecision() {
        #expect(!LayerTemplates.isAdded(installedByDefault: nil, state: state("x", hidden: true)))
        #expect(LayerTemplates.isAdded(installedByDefault: false, state: state("x", hidden: false)))
    }

    @Test func shipsDefaultGroupsAndWithholdsStoreOnlyOnes() {
        let added = LayerTemplates.addedGroupIds(groups, groupState: lookup([]))
        #expect(added.contains("g:transit"))
        #expect(!added.contains("g:terrain"))
        #expect(!added.contains("g:terrain:contours"))
    }

    @Test func addingARootBringsItsSubgroups() {
        let added = LayerTemplates.addedGroupIds(groups, groupState: lookup([state("g:terrain", hidden: false)]))
        #expect(added.contains("g:terrain:contours"))
    }

    @Test func removingARootRemovesAnExplicitlyAddedSubgroup() {
        let added = LayerTemplates.addedGroupIds(groups, groupState: lookup([
            state("g:terrain", hidden: true), state("g:terrain:contours", hidden: false),
        ]))
        #expect(!added.contains("g:terrain:contours"))
    }

    @Test func reparentedGroupGoesWithItsNewParent() {
        let added = LayerTemplates.addedGroupIds(groups, groupState: lookup([
            state("g:transit", hidden: true), state("g:terrain", hidden: false),
            state("g:terrain:contours", parentGroupId: "g:transit"),
        ]))
        #expect(!added.contains("g:terrain:contours"))
    }

    @Test func cyclicParentsResolveToRemoved() {
        let cyclic = [group("a", parent: "b"), group("b", parent: "a")]
        #expect(LayerTemplates.addedGroupIds(cyclic, groupState: lookup([])).isEmpty)
    }

    @Test func layerMembershipCascadesFromItsGroup() {
        let groupIds = Set(groups.map(\.templateId))
        func added(_ rows: [DefaultStateRow] = []) -> (String) -> Bool {
            let get = lookup(rows)
            let addedGroups = LayerTemplates.addedGroupIds(groups, groupState: get)
            return { id in
                LayerTemplates.isLayerAdded(layers.first { $0.templateId == id }!, layerState: get, addedGroupIds: addedGroups, groupTemplateIds: groupIds)
            }
        }
        #expect(added()("l:rail"))
        #expect(!added()("l:hillshade"))
        #expect(added([state("g:terrain", hidden: false)])("l:hillshade"))
        #expect(!added([state("g:terrain", hidden: false), state("l:hillshade", .layer, hidden: true)])("l:hillshade"))
        #expect(!added()("l:notes"))
        #expect(added([state("l:notes", .layer, hidden: false)])("l:notes"))
        #expect(added([state("l:hillshade", .layer, groupId: "user-group-1")])("l:hillshade"))
    }
}

struct DefaultLayerStateTests {
    @Test func visibilityIsOverrideThenStateThenTemplate() {
        var row = state("l:rail", .layer)
        let rail = LayerTemplate(templateId: "l:rail", name: "Rail", visible: false, order: 3, groupId: "g:transit")
        #expect(DefaultLayerState.project(rail, state: nil, visibilityOverride: nil).visible == false)
        row.visible = true
        #expect(DefaultLayerState.project(rail, state: row, visibilityOverride: nil).visible == true)
        #expect(DefaultLayerState.project(rail, state: row, visibilityOverride: false).visible == false)
    }

    @Test func stateOverridesOrderAndGroup() {
        var row = state("l:rail", .layer, groupId: "g:other")
        row.order = 9
        let rail = DefaultLayerState.project(
            LayerTemplate(templateId: "l:rail", name: "Rail", order: 3, groupId: "g:transit"), state: row, visibilityOverride: nil
        )
        #expect(rail.order == 9)
        #expect(rail.groupId == "g:other")
    }
}

struct IntegrationFilterTests {
    @Test func keepsWhatNeedsNoIntegrationAndComparesCaseInsensitively() {
        let available = LayerLibrary.integrationFilter(["Barrelman"])
        #expect(available(nil))
        #expect(available("barrelman"))
        #expect(!available("esri"))
    }

    @Test func libraryDropsGroupsWhoseIntegrationIsMissing() {
        let templates = DefaultTemplates(layers: layers, groups: groups)
        let without = LayerLibrary(templates: templates, state: [], configuredIntegrations: [], layerOverrides: [:], groupOverrides: [:])
        let with = LayerLibrary(templates: templates, state: [], configuredIntegrations: ["LOOM"], layerOverrides: [:], groupOverrides: [:])
        #expect(without.group("g:loom") == nil)
        #expect(with.group("g:loom") != nil)
    }
}

struct LayerArchiveTests {
    private func layer(_ id: String, _ groupId: String? = nil, archived: Bool = false) -> Layer {
        Layer(id: id, name: id, type: "custom", showInLayerSelector: true, visible: false, order: 0, groupId: groupId,
              isSubLayer: false, archivedAt: archived ? "2026-11-01T00:00:00.000Z" : nil)
    }

    private func group(_ id: String, _ parent: String? = nil, archived: Bool = false) -> LayerGroup {
        LayerGroup(id: id, name: id, showInLayerSelector: true, visible: false, order: 0, parentGroupId: parent,
                   archivedAt: archived ? "2026-11-01T00:00:00.000Z" : nil)
    }

    @Test func keepsEverythingWhenNothingIsArchived() {
        let result = LayerArchive.partition(layers: [layer("a"), layer("b", "g")], groups: [group("g")])
        #expect(result.layers.map(\.id) == ["a", "b"])
        #expect(result.archived.isEmpty)
    }

    @Test func anArchivedGroupTakesItsContents() {
        let result = LayerArchive.partition(
            layers: [layer("top"), layer("inner", "g"), layer("deep", "child")],
            groups: [group("g", archived: true), group("child", "g")]
        )
        #expect(result.layers.map(\.id) == ["top"])
        #expect(result.groups.isEmpty)
        #expect(result.archived == ["g"])
    }

    @Test func listsOnlyTheOutermostArchivedItem() {
        let result = LayerArchive.partition(layers: [layer("inner", "g", archived: true)], groups: [group("g", archived: true)])
        #expect(result.archived == ["g"])
    }

    @Test func archivesOneLayerInALiveGroup() {
        let result = LayerArchive.partition(layers: [layer("kept", "g"), layer("gone", "g", archived: true)], groups: [group("g")])
        #expect(result.layers.map(\.id) == ["kept"])
        #expect(result.archived == ["gone"])
    }

    @Test func survivesAParentCycle() {
        #expect(LayerArchive.partition(layers: [], groups: [group("a", "b"), group("b", "a")]).groups.map(\.id) == ["a", "b"])
    }
}

struct LayerTreeTests {
    private func layer(_ id: String, _ order: Double, _ groupId: String? = nil, sub: Bool = false) -> Layer {
        Layer(id: id, name: id, type: "custom", showInLayerSelector: true, visible: false, order: order, groupId: groupId, isSubLayer: sub)
    }

    private func group(_ id: String, _ order: Double, _ parent: String? = nil) -> LayerGroup {
        LayerGroup(id: id, name: id, showInLayerSelector: true, visible: false, order: order, parentGroupId: parent)
    }

    // transit ─ bus, rail; plus an ungrouped layer and a sub-layer.
    private var groups: [LayerGroup] { [group("rail", 1, "transit"), group("transit", 0), group("bus", 0, "transit")] }
    private var layers: [Layer] {
        [layer("l-ungrouped", 1), layer("l-bus-2", 1, "bus"), layer("l-bus-1", 0, "bus"), layer("l-rail", 0, "rail"), layer("l-sub", 0, sub: true)]
    }

    @Test func nestsAndOrdersBothLevels() {
        let tree = LayerTree.buildGroupTree(layers: layers, groups: groups)
        #expect(tree.map(\.id) == ["transit"])
        #expect(tree[0].children.map(\.id) == ["bus", "rail"])
        #expect(tree[0].children[0].layers.map(\.id) == ["l-bus-1", "l-bus-2"])
        #expect(LayerTree.findGroupNode("rail", in: tree)?.layers.map(\.id) == ["l-rail"])
        #expect(LayerTree.findGroupNode("ferry", in: tree) == nil)
    }

    @Test func rollsDescendantCountsUp() {
        let counts = LayerTree.buildGroupLayerCounts(layers: layers, groups: groups)
        #expect(counts["bus"] == 2)
        #expect(counts["rail"] == 1)
        #expect(counts["transit"] == 3)
    }

    @Test func countsTerminateOnACycle() {
        let counts = LayerTree.buildGroupLayerCounts(layers: [layer("x", 0, "a")], groups: [group("a", 0, "b"), group("b", 0, "a")])
        #expect(counts["a"] == 1)
        #expect(counts["b"] == 0)
    }

    @Test func interleavesTopLevelItemsByOrder() {
        #expect(LayerTree.mainReorderableItems(layers: layers, groups: groups).map(\.id) == ["transit", "l-ungrouped"])
    }
}
