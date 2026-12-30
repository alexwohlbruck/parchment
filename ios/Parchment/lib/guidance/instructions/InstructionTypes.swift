import Foundation
import ParchmentKit

// The web's `lib/guidance/instructions/instruction.types.ts`: an instruction as parts, so the generator never builds a
// sentence: what to do, onto what, past which landmark, in which lane.

nonisolated enum AnchorKind: String, Equatable, Sendable {
    case trafficSignals = "traffic_signals", stop, giveWay = "give_way", railCrossing = "rail_crossing"
    case bridge, tunnel, overpass, intersection
}

/// A landmark seen just before the maneuver. `at`: the maneuver is at it; `after`: it's passed just before; `past`: an
/// intersection to go through first, so the turn isn't taken early; `before`: the turn comes first.
nonisolated struct Anchor: Equatable, Sendable {
    nonisolated enum Relation: String, Equatable, Sendable {
        case at, after, past, before
    }

    var kind: AnchorKind
    var relation: Relation
    /// A light at the corner a walker turns at, said within the turn: "Turn right before the light".
    var corner = false
    /// Counted from the traveller, for a light.
    var ordinal: Int?
    /// Route distance of the landmark.
    var s: Double
}

nonisolated enum ActionKind: Equatable, Sendable {
    case turn, fork, endOfRoad, stay, exit, roundabout, stairs, escalator, elevator, footbridge, ramp, passage, station
    case twoStage, crosswalk, arrive, depart
}

nonisolated enum InstructionAction: Equatable, Sendable {
    case turn(ManeuverKind)
    case fork(RoadSide)
    case endOfRoad(RoadSide)
    /// Straight on or keeping to one side, without leaving the road.
    case stay(ManeuverKind)
    case exit(RoadSide, number: String?)
    case roundabout(exit: Int?, through: Bool)
    case stairs(side: RoadSide?, FloorChange)
    case escalator(FloorChange)
    case elevator(FloorChange)
    case footbridge
    /// Switchbacks up or down, as onto a bridge.
    case ramp(RampShape)
    case passage(Passage)
    case station(StationVisit)
    /// Across the road turned onto, then across the one left, from a protected lane on the near side.
    case twoStage(RoadSide)
    /// `first` is unused: the crossing is the whole action.
    case crosswalk(StepCrossing)
    case arrive(side: RoadSide?, home: Bool)
    case depart(heading: Cardinal, along: Bool)

    var kind: ActionKind {
        switch self {
        case .turn: .turn
        case .fork: .fork
        case .endOfRoad: .endOfRoad
        case .stay: .stay
        case .exit: .exit
        case .roundabout: .roundabout
        case .stairs: .stairs
        case .escalator: .escalator
        case .elevator: .elevator
        case .footbridge: .footbridge
        case .ramp: .ramp
        case .passage: .passage
        case .station: .station
        case .twoStage: .twoStage
        case .crosswalk: .crosswalk
        case .arrive: .arrive
        case .depart: .depart
        }
    }
}

nonisolated enum DismountPlace: String, Equatable, Sendable {
    case sidewalk, path, plaza, crosswalk, bridge, park, stairs
}

/// Where a rider gets off and pushes, and for how far.
nonisolated struct Dismount: Equatable, Sendable {
    var place: DismountPlace
    var meters: Double
    var direction: Vertical?
}

/// Which lanes to be in: one lane by its place from an edge, or a run of lanes on one side.
nonisolated enum LaneAdvice: Equatable, Sendable {
    case lane(from: RoadSide, ordinal: Int)
    case lanes(side: LaneHint.Side, count: Int)
}

/// A park entered or a plaza crossed, named when it has one.
nonisolated struct NamedPlace: Equatable, Sendable {
    var name: String?
}

nonisolated struct RichInstruction: Equatable, Sendable {
    nonisolated struct Then: Equatable, Sendable {
        var instruction: RichInstruction
        var immediately: Bool
    }

    var action: InstructionAction
    /// The maneuver the action makes, for lane advice and chaining.
    var maneuver: ManeuverKind
    var target: RoadLabel?
    /// Where the signs point.
    var toward: String?
    var anchor: Anchor?
    var lanes: LaneAdvice?
    /// The park the maneuver enters, on foot.
    var park: NamedPlace?
    /// The plaza the maneuver sets off across, on foot.
    var plaza: NamedPlace?
    /// A street crossed on foot as part of a turn.
    var crossing: StepCrossing?
    /// On foot, where a path or a departure leads: the next street or park along it.
    var leadsTo: String?
    /// The destination's side, when this crossing is the last thing before it.
    var arrival: RoadSide?
    /// The bike lane of the road taken, where it's on the far side.
    var bikeLane: RoadSide?
    var dismount: Dismount?
    private var chain: [Then] = []

    init(action: InstructionAction, maneuver: ManeuverKind, target: RoadLabel? = nil, crossing: StepCrossing? = nil) {
        self.action = action
        self.maneuver = maneuver
        self.target = target
        self.crossing = crossing
    }

    var then: Then? {
        get { chain.first }
        set { chain = newValue.map { [$0] } ?? [] }
    }
}
