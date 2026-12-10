import AppIntents
import CoreLocation
import ParchmentKit
import SwiftUI
import WidgetKit

struct TripTimeEntry: TimelineEntry {
    enum Content {
        case trip(PlatformSnapshot.Frequent, mode: String, TripTime?)
        case signedOut, noPlaces
    }

    let date: Date
    let content: Content
}

/// Travel time from the last fix the system shares (never a fresh one) in the mode directions last used. Every 30 minutes,
/// every 2 hours overnight, and whenever the app comes back.
struct TripTimeProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> TripTimeEntry {
        TripTimeEntry(date: .now, content: .noPlaces)
    }

    func snapshot(for configuration: TripTimeWidgetConfiguration, in context: Context) async -> TripTimeEntry {
        await entry(configuration)
    }

    func timeline(for configuration: TripTimeWidgetConfiguration, in context: Context) async -> Timeline<TripTimeEntry> {
        Timeline(entries: [await entry(configuration)], policy: .after(TripTimeReload.next(after: .now)))
    }

    @MainActor
    private func entry(_ configuration: TripTimeWidgetConfiguration) async -> TripTimeEntry {
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else {
            return TripTimeEntry(date: .now, content: .signedOut)
        }
        guard let place = configuration.place?.frequent ?? snapshot.home else { return TripTimeEntry(date: .now, content: .noPlaces) }
        let mode = snapshot.mode ?? "driving"
        guard let here = CLLocationManager().location?.coordinate else {
            return TripTimeEntry(date: .now, content: .trip(place, mode: mode, nil))
        }
        let trip = try? await TripTimeService.plan(from: Coordinates(lat: here.latitude, lng: here.longitude), to: place, mode: mode, api: api)
        return TripTimeEntry(date: .now, content: .trip(place, mode: mode, trip))
    }
}

struct TripTimeWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "trip-time", intent: TripTimeWidgetConfiguration.self, provider: TripTimeProvider()) { entry in
            TripTimeWidgetView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.tripTime.title")
        .description("platform.widget.tripTime.description")
        .supportedFamilies([.systemSmall, .accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

struct TripTimeWidgetView: View {
    let entry: TripTimeEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut:
            WidgetMessage(text: "platform.widget.signIn")
        case .noPlaces:
            WidgetMessage(text: "platform.widget.noPlaces", systemImage: "house.fill")
        case .trip(let place, let mode, let trip):
            content(place, mode: trip?.mode ?? mode, trip: trip)
                .widgetURL(AppLinks.directions(to: .init(coordinates: place.coordinates, name: place.name, mode: mode)))
        }
    }

    @ViewBuilder
    private func content(_ place: PlatformSnapshot.Frequent, mode: String, trip: TripTime?) -> some View {
        let minutes = trip.map { DurationFormat.long($0.duration) }
        let leave = trip?.leaveIn(now: entry.date).map { t("directions.advice.status.leaveIn", ["minutes": $0]) }
        switch family {
        case .accessoryInline:
            Label {
                Text(verbatim: [place.name, minutes].compactMap { $0 }.joined(separator: " · "))
            } icon: {
                Image(systemName: TravelModeEnum.symbol(mode))
            }
        case .accessoryCircular:
            VStack(spacing: 0) {
                Image(systemName: FrequentEntity.symbol(place.type)).font(.caption).widgetAccentable()
                Text(verbatim: trip.map { String(Int(($0.duration / 60).rounded())) } ?? "–").font(.title3.weight(.semibold)).monospacedDigit()
                Text(verbatim: t("directions.duration.minutes")).font(.caption2)
            }
        case .accessoryRectangular:
            VStack(alignment: .leading, spacing: 1) {
                Label(place.name, systemImage: FrequentEntity.symbol(place.type)).font(.headline).widgetAccentable().lineLimit(1)
                Label {
                    Text(verbatim: minutes ?? "–")
                } icon: {
                    Image(systemName: TravelModeEnum.symbol(mode))
                }
                .font(.body.weight(.semibold))
                if let leave { Text(verbatim: leave).font(.caption).foregroundStyle(.secondary) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        default:
            VStack(alignment: .leading, spacing: 2) {
                HStack {
                    Image(systemName: FrequentEntity.symbol(place.type))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(width: 30, height: 30)
                        .background(.tint, in: .circle)
                    Spacer()
                    Image(systemName: TravelModeEnum.symbol(mode)).font(.subheadline).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Text(verbatim: place.name).font(.subheadline.weight(.semibold)).lineLimit(1)
                Text(verbatim: minutes ?? "–").font(.title2.weight(.bold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
                if let leave {
                    Text(verbatim: leave).font(.caption.weight(.medium)).foregroundStyle(.tint).lineLimit(1)
                } else if let trip {
                    Text(trip.arrive, style: .time).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
}
