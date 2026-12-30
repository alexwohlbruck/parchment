import CoreGraphics
import Testing
@testable import Parchment

/// iPhone Duo's poses: the layout each picks, and the card kept clear of the fold.
struct HingeTests {
    private let inner = CGSize(width: 669, height: 917)
    private let across = CGRect(x: 0, y: 450, width: 669, height: 20)
    private let down = CGRect(x: 325, y: 0, width: 20, height: 917)

    @Test func halfOpenAcrossTheWindowIsTabletop() {
        let hinge = Hinge(pose: .partiallyOpen, division: across)
        #expect(hinge.isTabletop)
        #expect(LayoutMode(regularWidth: true, hinge: hinge) == .tabletop)
        #expect(LayoutMode(regularWidth: false, hinge: hinge) == .tabletop)
    }

    @Test(arguments: [Hinge.Pose.open, .closed])
    func flatOrClosedKeepsTheWindowsLayout(_ pose: Hinge.Pose) {
        let hinge = Hinge(pose: pose, division: across)
        #expect(LayoutMode(regularWidth: true, hinge: hinge) == .wide)
        #expect(LayoutMode(regularWidth: false, hinge: hinge) == .phone)
    }

    @Test func halfOpenWithoutAFoldInTheWindowIsNotTabletop() {
        #expect(!Hinge(pose: .partiallyOpen).isTabletop)
        #expect(!Hinge(pose: .partiallyOpen, division: down).isTabletop)
        #expect(LayoutMode(regularWidth: true, hinge: Hinge(pose: .partiallyOpen)) == .wide)
    }

    @Test func noHingeLeavesPhonesAndTabletsAlone() {
        #expect(LayoutMode(regularWidth: true, hinge: Hinge()) == .wide)
        #expect(LayoutMode(regularWidth: false, compactHeight: true, hinge: Hinge()) == .landscape)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge()) == FloatingSheetMetrics.compactWidth)
    }

    @Test func tabletopCardFillsTheWidthBelowTheFold() {
        let hinge = Hinge(pose: .partiallyOpen, division: across)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .tabletop, hinge: hinge) == CGFloat(669 - 24))
        #expect(FloatingSheetMetrics.tabletopHeight(window: inner, hinge: hinge) == CGFloat(917 - 470 - 24))
        #expect(FloatingSheetMetrics.tabletopHeight(window: inner, hinge: hinge, safeBottom: 34) == CGFloat(917 + 34 - 470 - 24))
        #expect(FloatingSheetMetrics.tabletopCover(window: inner, hinge: hinge, safeBottom: 20) == CGFloat(917 - 450 + 20))
    }

    @Test func tabletopValuesAreNilOrZeroOtherwise() {
        let flat = Hinge(pose: .open, division: across)
        #expect(FloatingSheetMetrics.tabletopHeight(window: inner, hinge: flat) == nil)
        #expect(FloatingSheetMetrics.tabletopCover(window: inner, hinge: flat, safeBottom: 20) == 0)
    }

    @Test func theCardStopsShortOfAVerticalFold() {
        let narrow = CGRect(x: 320, y: 0, width: 20, height: 917)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(pose: .open, division: narrow)) == CGFloat(320 - 24))
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(pose: .open, division: down)) == CGFloat(325 - 24))
    }

    @Test func bookPostureGivesTheCardTheLeadingHalf() {
        let window = CGSize(width: 867, height: 635)
        let hinge = Hinge(pose: .partiallyOpen, division: CGRect(x: 455.5, y: 0, width: 40, height: 669))
        #expect(hinge.isBook)
        #expect(!hinge.isTabletop)
        #expect(LayoutMode(regularWidth: true, hinge: hinge) == .wide)
        #expect(FloatingSheetMetrics.width(window: window, layout: .wide, hinge: hinge) == CGFloat(455.5 - 24))
    }

    @Test func flatWithAVerticalFoldKeepsTheUsualCard() {
        let hinge = Hinge(pose: .open, division: CGRect(x: 455.5, y: 0, width: 40, height: 669))
        #expect(!hinge.isBook)
        #expect(FloatingSheetMetrics.width(window: CGSize(width: 867, height: 635), layout: .wide, hinge: hinge) == FloatingSheetMetrics.compactWidth)
    }

    @Test func phoneSheetsIgnoreTheFold() {
        let hinge = Hinge(pose: .partiallyOpen, division: CGRect(x: 200, y: 0, width: 20, height: 600))
        #expect(FloatingSheetMetrics.width(window: CGSize(width: 400, height: 600), layout: .phone, hinge: hinge) == FloatingSheetMetrics.compactWidth)
    }

    @Test func aPhoneSheetsPeekStaysUnderHalfAndLosesTheSafeArea() {
        #expect(SheetPeek.height(content: 300, bottomInset: 34, screenHeight: 874, usesCard: false) == 266)
        #expect(SheetPeek.height(content: 500, bottomInset: 34, screenHeight: 874, usesCard: false) == CGFloat(874 / 2 - 24))
    }

    @Test func aFixedPeekGrowsToShowThePagesBar() {
        #expect(SheetPeek.clearingBar(178, peek: 125, limit: 413) == 186)
        #expect(SheetPeek.clearingBar(178, peek: 125, below: 8, limit: 413) == 194)
        #expect(SheetPeek.clearingBar(80, peek: 125, limit: 413) == 125)
        #expect(SheetPeek.clearingBar(nil, peek: 125, limit: 413) == 125)
        #expect(SheetPeek.clearingBar(600, peek: 125, limit: 413) == 413)
    }

    @Test func theCardsPeekIsTheWholeContent() {
        #expect(SheetPeek.height(content: 340.4, bottomInset: 34, screenHeight: 669, usesCard: true) == 340)
    }

    @Test func theCardNeverGoesBelowTheMinimumWidth() {
        let early = CGRect(x: 150, y: 0, width: 20, height: 917)
        #expect(FloatingSheetMetrics.width(window: inner, layout: .wide, hinge: Hinge(pose: .open, division: early)) == CompactWidth.minimum)
    }

    @Test func aShortWideCardsHalfRisesToTwoThirds() {
        let open = FloatingSheetMetrics.Heights(peek: 80, half: nil, available: 611, wide: true)
        #expect(open.half == CGFloat(611) * 2 / 3)
        let measured = FloatingSheetMetrics.Heights(peek: 80, half: 500, available: 611, wide: true)
        #expect(measured.half == 500)
    }

    @Test func tallCardsAndPhonesOnTheirSideKeepHalf() {
        #expect(FloatingSheetMetrics.Heights(peek: 80, half: nil, available: 900, wide: true).half == 450)
        #expect(FloatingSheetMetrics.Heights(peek: 80, half: nil, available: 330).half == 165)
    }

    @Test func inBookPostureWhatSitsBesideTheCardStartsPastTheFold() {
        let book = Hinge(pose: .partiallyOpen, division: CGRect(x: 455.5, y: 0, width: 40, height: 669))
        #expect(FloatingSheetMetrics.clearOfFold(443.5, hinge: book) == 495.5)
        #expect(FloatingSheetMetrics.clearOfFold(0, hinge: book) == 0)
        #expect(FloatingSheetMetrics.clearOfFold(443.5, hinge: Hinge(pose: .open, division: book.division)) == 443.5)
    }

    @Test func aHalfOpenPageKeepsToOneSideOfTheFold() {
        let window = CGSize(width: 867, height: 635)
        let book = Hinge(pose: .partiallyOpen, division: CGRect(x: 455.5, y: 0, width: 40, height: 635))
        #expect(book.pageRoom(in: window) == CGSize(width: 455.5, height: 635))
        let tabletop = Hinge(pose: .partiallyOpen, division: CGRect(x: 0, y: 373.5, width: 669, height: 40))
        #expect(tabletop.pageRoom(in: CGSize(width: 669, height: 835)) == CGSize(width: 669, height: 373.5))
        #expect(Hinge(pose: .open).pageRoom(in: window) == window)
        #expect(Hinge().pageRoom(in: window) == window)
    }

    /// Folding tabletop to a sideways cover reads tabletop, phone for a moment, then landscape.
    @Test func foldingToACoverOnItsSideNeverPresentsThePhoneSheetOnTheWay() {
        let closed = Hinge(pose: .closed, division: across)
        let passing = LayoutMode(regularWidth: false, hinge: closed)
        let settled = LayoutMode(regularWidth: false, compactHeight: true, hinge: closed)
        #expect(passing == .phone)
        #expect(passing.holdsPhoneSheet(after: .tabletop))
        #expect(settled == .landscape)
        #expect(!settled.holdsPhoneSheet(after: passing))
    }

    @Test func thePhoneSheetPresentsAtOnceWhenNoCardWasUp() {
        #expect(!LayoutMode.phone.holdsPhoneSheet(after: .phone))
        #expect(LayoutMode.phone.holdsPhoneSheet(after: .landscape))
        #expect(LayoutMode.phone.holdsPhoneSheet(after: .wide))
    }
}
