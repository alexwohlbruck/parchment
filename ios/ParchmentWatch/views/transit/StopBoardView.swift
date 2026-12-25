import ParchmentKit
import SwiftUI

/// A saved stop's departures (31d).
struct StopBoardView: View {
    @State private var model: StopBoardModel
    @State private var session = WatchSessionStore.shared

    init(stop: WatchContext.Stop) {
        _model = State(initialValue: StopBoardModel(stop: stop))
    }

    var body: some View {
        TimelineView(.everyMinute) { timeline in
            List {
                switch model.state {
                case .loading:
                    ProgressView().frame(maxWidth: .infinity)
                case .offline:
                    Text(t("watch.offline.times"))
                        .foregroundStyle(.secondary)
                case .loaded(let station):
                    if let station = station.map({ NearbyDepartures.at(timeline.date, [$0])[0] }), !station.lines.isEmpty {
                        ForEach(station.lines) { line in
                            DepartureRow(station: station, line: line, now: timeline.date)
                        }
                    } else {
                        Text(t("platform.widget.noDepartures"))
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .navigationTitle(Text(verbatim: model.stop.name))
        .task { await model.refresh(api: session.api) }
    }
}
