#if DEBUG
import ParchmentKit
import SwiftUI
import WidgetKit

/// `-watch-screen complications`: every complication family drawn from the widget extension's own views on fixture
/// data, tinted as a watch face draws them and in full colour as the Smart Stack does. The simulator can't script
/// a watch face, so this is how they're shot.
struct ComplicationGallery: View {
    private let now = Date.now

    /// `complications` (rectangular on a face), `complications-small` (circular, corner, inline) or `smart-stack`.
    let page: String

    var body: some View {
        GeometryReader { proxy in
            let width = proxy.size.width
            List {
                switch page {
                case "complications-small":
                    HStack {
                        family(.accessoryCircular, width: width * 0.3, height: width * 0.3, mode: .accented) {
                            LeaveByComplicationView(entry: leave, family: .accessoryCircular)
                        }
                        family(.accessoryCircular, width: width * 0.3, height: width * 0.3, mode: .accented) {
                            DirectionsHomeView(entry: home, family: .accessoryCircular)
                        }
                    }
                    HStack {
                        family(.accessoryCorner, width: width * 0.24, height: width * 0.24, mode: .accented) {
                            LeaveByComplicationView(entry: leave, family: .accessoryCorner)
                        }
                        family(.accessoryCorner, width: width * 0.24, height: width * 0.24, mode: .accented) {
                            DirectionsHomeView(entry: home, family: .accessoryCorner)
                        }
                    }
                    family(.accessoryInline, width: width * 0.9, height: 22, mode: .accented) {
                        LeaveByComplicationView(entry: leave, family: .accessoryInline)
                    }
                default:
                    let mode: WidgetRenderingMode = page == "smart-stack" ? .fullColor : .accented
                    family(.accessoryRectangular, width: width * 0.9, height: width * 0.4, mode: mode) {
                        LeaveByComplicationView(entry: leave, family: .accessoryRectangular)
                    }
                    family(.accessoryRectangular, width: width * 0.9, height: width * 0.4, mode: mode) {
                        NearbyComplicationView(entry: nearby)
                    }
                }
            }
        }
    }

    private func family(_ family: WidgetFamily, width: CGFloat, height: CGFloat, mode: WidgetRenderingMode,
                        @ViewBuilder content: () -> some View) -> some View {
        content()
            .environment(\.widgetRenderingMode, mode)
            .frame(width: width, height: height)
            .tint(mode == .accented ? .orange : nil)
            .accessibilityLabel(Text(verbatim: "\(family)"))
    }

    private var leave: LeaveByEntry {
        let home = WatchFixture.context("home")!.frequents[0]
        let plan = WatchFixture.route(to: WatchDestination(name: home.name, coordinates: home.coordinates), mode: "transit", now: now).plan
        return LeaveByEntry(date: now, leave: .init(destination: LeaveByDestination(id: home.id, kind: .home, name: home.name,
                                                                                    coordinates: home.coordinates, path: home.path), plan: plan))
    }

    private var nearby: NearbyEntry { NearbyEntry(date: now, station: WatchFixture.stations(now: now)[0]) }

    private var home: DirectionsHomeEntry {
        DirectionsHomeEntry(date: now, home: .init(destination: WatchDestination(name: "Home", coordinates: WatchFixture.here), seconds: 38 * 60))
    }
}
#endif
