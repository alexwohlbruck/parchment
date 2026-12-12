import Foundation
import GRDB
import Testing
@testable import Parchment
import ParchmentKit

private let start = Date(timeIntervalSince1970: 1_800_000_000)

private func fix(_ seconds: Double, north meters: Double = 0, accuracy: Double = 8, course: Double? = nil) -> RecordingFix {
    RecordingFix(time: start.addingTimeInterval(seconds), lat: 35.0 + meters / 111_195, lng: -80.0, accuracy: accuracy, course: course)
}

/// 18d · *Points kept while moving*.
struct ThinningTests {
    @Test func keepsTheFirstAccurateFixAndDropsInaccurateOnes() {
        #expect(Thinning.keep(fix(0), after: nil, activity: .walking, mode: .routes))
        #expect(!Thinning.keep(fix(0, accuracy: 60), after: nil, activity: .walking, mode: .routes))
        #expect(Thinning.keep(fix(0, accuracy: 150), after: nil, activity: .walking, mode: .places))
        #expect(!Thinning.keep(fix(0, accuracy: -1), after: nil, activity: .walking, mode: .routes))
    }

    @Test func needsDistanceAndTimeByActivity() {
        let last = fix(0)
        #expect(Thinning.keep(fix(5, north: 16), after: last, activity: .walking, mode: .routes))
        #expect(!Thinning.keep(fix(4, north: 16), after: last, activity: .walking, mode: .routes))
        #expect(!Thinning.keep(fix(5, north: 14), after: last, activity: .walking, mode: .routes))
        #expect(Thinning.keep(fix(4, north: 26), after: last, activity: .cycling, mode: .routes))
        #expect(!Thinning.keep(fix(3, north: 40), after: last, activity: .driving, mode: .routes))
        #expect(Thinning.keep(fix(3, north: 51), after: last, activity: .driving, mode: .routes))
    }

    @Test func keepsATurnAndAMinutesWait() {
        #expect(Thinning.keep(fix(1, north: 6, course: 120), after: fix(0, course: 80), activity: .driving, mode: .routes))
        #expect(!Thinning.keep(fix(1, north: 6, course: 100), after: fix(0, course: 80), activity: .driving, mode: .routes))
        #expect(Thinning.keep(fix(61, north: 9), after: fix(0), activity: .walking, mode: .routes))
        #expect(!Thinning.keep(fix(61, north: 7), after: fix(0), activity: .walking, mode: .routes))
    }

    @Test func dropsOlderAndCachedFixes() {
        #expect(!Thinning.keep(fix(0, north: 100), after: fix(10), activity: .walking, mode: .routes))
        #expect(Thinning.isStale(fix(0), now: start.addingTimeInterval(11)))
        #expect(!Thinning.isStale(fix(0), now: start.addingTimeInterval(9)))
    }
}

/// 18d · *Stays*, without motion.
struct StayDetectorTests {
    @Test func fiveMinutesWithin100MetresIsAStayAndLeaving150EndsIt() {
        var detector = StayDetector()
        #expect(detector.add(fix(0, north: 500)) == nil)
        var events: [StayDetector.Event] = []
        for i in 0...10 { if let event = detector.add(fix(60 + Double(i) * 30, north: Double(i % 3) * 20)) { events.append(event) } }
        guard case .arrived(_, let at)? = events.first else { Issue.record("no arrival"); return }
        #expect(at == start.addingTimeInterval(60))
        #expect(detector.isStaying)
        #expect(detector.add(fix(500, north: 100)) == nil)
        guard case .departed(_, let left)? = detector.add(fix(560, north: 300)) else { Issue.record("no departure"); return }
        #expect(left == start.addingTimeInterval(560))
    }
}

/// 18d · *What a point looks like*.
struct OverlandFeatureTests {
    @Test func encodesTheFieldsDawarichKeepsAndLeavesOutUnknowns() {
        var point = RecordingFix(time: Date(timeIntervalSince1970: 1_796_652_191.4), lat: 35.227_094, lng: -80.843_128, accuracy: 8,
                                 altitude: 221, verticalAccuracy: 4, speed: 1.4, course: 270)
        let feature = OverlandFeature.encode(point, motion: .walking, battery: RecordingBattery(state: .unplugged, level: 0.82),
                                             deviceId: OverlandFeature.deviceId("3F9A1C2E-1111-2222"))
        #expect(feature["geometry"]?["coordinates"] == .array([.number(-80.84313), .number(35.22709)]))
        let p = feature["properties"]!
        #expect(p["timestamp"]?.stringValue == "2026-12-07T14:03:11Z")
        #expect(p["motion"] == .array([.string("walking")]))
        #expect(p["battery_state"]?.stringValue == "unplugged" && p["battery_level"] == .number(0.82))
        #expect(p["device_id"]?.stringValue == "parchment-ios-3f9a1c2e")
        #expect(Set(p.objectValue!.keys) == ["timestamp", "horizontal_accuracy", "altitude", "vertical_accuracy", "speed", "course",
                                             "motion", "battery_state", "battery_level", "device_id"])
        point.speed = -1
        point.course = nil
        point.altitude = nil
        let bare = OverlandFeature.encode(point, motion: .unknown, battery: nil, deviceId: "d")["properties"]!.objectValue!
        #expect(Set(bare.keys) == ["timestamp", "horizontal_accuracy", "vertical_accuracy", "device_id"])
    }
}

/// 18d · *Batches* and the upload result table.
struct RecordingUploadTests {
    @Test func readsDawarichsAnswers() {
        #expect([201, 401, 422, 429, 500, 503, 400, 404].map(RecordingUpload.outcome)
            == [.saved, .refused, .split, .retry, .retry, .retry, .failed, .failed])
    }

    @Test func batchesAtOneHundredPointsOrAFifteenMinuteOldPoint() {
        let now = start.addingTimeInterval(3600)
        #expect(!RecordingUpload.isDue(count: 0, oldest: nil, now: now))
        #expect(RecordingUpload.isDue(count: 100, oldest: now, now: now))
        #expect(!RecordingUpload.isDue(count: 99, oldest: now.addingTimeInterval(-60), now: now))
        #expect(RecordingUpload.isDue(count: 1, oldest: now.addingTimeInterval(-15 * 60), now: now))
    }
}

/// 18d · *The steps*, for each starting state.
struct BackgroundLocationStepsTests {
    @Test func runsOnlyTheUndecidedSteps() {
        typealias S = BackgroundLocationSteps
        #expect(S.next(.notDetermined, alwaysAsked: false, precise: true, motion: .allowed, reason: .recording) == .requestAlways)
        #expect(S.next(.whenInUse, alwaysAsked: false, precise: true, motion: .allowed, reason: .recording) == .requestAlways)
        #expect(S.next(.whenInUse, alwaysAsked: true, precise: true, motion: .allowed, reason: .sharing) == .settings)
        #expect(S.next(.denied, alwaysAsked: false, precise: true, motion: .allowed, reason: .recording) == .settings)
        #expect(S.next(.always, alwaysAsked: true, precise: false, motion: .allowed, reason: .recording) == .precise)
        #expect(S.next(.always, alwaysAsked: true, precise: false, motion: .notDetermined, reason: .sharing) == .done)
        #expect(S.next(.always, alwaysAsked: true, precise: true, motion: .notDetermined, reason: .recording) == .motion)
        #expect(S.next(.always, alwaysAsked: true, precise: true, motion: .denied, reason: .recording) == .done)
    }
}

/// The buffer seals every point and gives them back oldest first.
struct RecordingBufferTests {
    private func buffer() throws -> RecordingBuffer {
        let url = FileManager.default.temporaryDirectory.appending(path: "recording-\(UUID().uuidString).sqlite")
        let pool = try AppDatabase.open(at: url, migrator: AccountSchema.migrator)
        return RecordingBuffer(database: AccountDatabase(pool: pool), vault: LocalVault(accountId: "a", key: Data(repeating: 7, count: 32)))
    }

    @Test func sealsPointsAndBatchesTheOldestFirst() async throws {
        let buffer = try buffer()
        let points = (0..<3).map { (recordedAt: start.addingTimeInterval(Double($0)), feature: JSONValue.object(["n": .number(Double($0)), "lat": .number(35.22709)])) }
        try await buffer.append(points, now: start)
        let raw = try await buffer.database.pool.read { try Data.fetchAll($0, sql: "SELECT point FROM recording_points") }
        #expect(!raw.contains { String(decoding: $0, as: UTF8.self).contains("35.22709") })
        let batch = try #require(try await buffer.oldestBatch(limit: 2))
        #expect(batch.features.map { $0["n"] } == [.number(0), .number(1)])
        try await buffer.drop(through: batch.through)
        #expect(try await buffer.count() == 1)
    }

    @Test func dropsPointsPastFourteenDays() async throws {
        let buffer = try buffer()
        let dropped = try await buffer.append([(start.addingTimeInterval(-15 * 86_400), .object([:])), (start, .object([:]))], now: start)
        #expect(dropped == 1)
        #expect(try await buffer.count() == 1)
    }
}
