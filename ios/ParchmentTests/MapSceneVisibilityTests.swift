import Testing
import UIKit
@testable import Parchment

@MainActor
struct MapSceneVisibilityTests {
    private final class Scenes {
        let center = NotificationCenter()
        let phone = NSObject()
        let car = NSObject()
        var phoneForeground = false
        var appBackground = false
        var draws: [Bool] = []

        func observe() -> MapSceneVisibility {
            MapSceneVisibility(center: center, scene: { (self.phone, self.phoneForeground) },
                               appBackground: { self.appBackground }, display: { self.draws.append($0) })
        }
    }

    @Test func sceneChangesAffectOnlyTheirOwnMap() {
        let scenes = Scenes()
        let visibility = scenes.observe()
        defer { withExtendedLifetime(visibility) {} }
        scenes.center.post(name: UIScene.didEnterBackgroundNotification, object: scenes.car)
        scenes.center.post(name: UIScene.willEnterForegroundNotification, object: scenes.car)
        #expect(scenes.draws.isEmpty)
        scenes.center.post(name: UIScene.didEnterBackgroundNotification, object: scenes.phone)
        #expect(scenes.draws == [false])
        scenes.phoneForeground = true
        scenes.center.post(name: UIScene.willEnterForegroundNotification, object: scenes.phone)
        #expect(scenes.draws == [false, true])
    }

    @Test func lateOpenAndAppResumeRespectBothVisibilityConditions() async {
        let scenes = Scenes()
        var visibility: MapSceneVisibility? = scenes.observe()
        visibility?.reconcile()
        #expect(scenes.draws == [false])
        // The app resumes for the car. Its renderer may show all maps during this notification.
        scenes.center.post(name: UIApplication.willEnterForegroundNotification, object: nil)
        await withCheckedContinuation { (done: CheckedContinuation<Void, Never>) in
            DispatchQueue.main.async { done.resume() }
        }
        #expect(scenes.draws == [false, false])
        scenes.appBackground = true
        scenes.phoneForeground = true
        scenes.center.post(name: UIScene.willEnterForegroundNotification, object: scenes.phone)
        #expect(scenes.draws.last == false)
        scenes.appBackground = false
        scenes.center.post(name: UIApplication.didBecomeActiveNotification, object: nil)
        #expect(scenes.draws.last == true)
        visibility = nil
        let before = scenes.draws
        scenes.center.post(name: UIScene.didEnterBackgroundNotification, object: scenes.phone)
        #expect(scenes.draws == before)
    }
}
