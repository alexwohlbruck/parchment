import ParchmentKit
import SwiftUI

/// Which run the rider is on, when the ride can't tell (`VehicleQuestion.vue`): the likely runs as rows, and None of these.
struct VehicleQuestionCard: View {
    let question: VehicleSwitchStore.Question
    let onAnswer: (VehicleCandidate?) -> Void

    @Environment(\.locale) private var locale

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(verbatim: t("guidance.transit.whichVehicle.\(RouteType.key(question.routeType.map { .planner($0) }))"))
                .font(.headline)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .padding(.horizontal, 16)
            ForEach(question.options, id: \.candidate.tripId) { option in
                Divider().padding(.leading, 16)
                Button { onAnswer(option.candidate) } label: { row(option.candidate) }
                    .buttonStyle(.plain)
            }
            Divider().padding(.leading, 16)
            Button { onAnswer(nil) } label: {
                Text("guidance.transit.noneOfThese").font(.body).frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
            }
            .padding(.horizontal, 16)
        }
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
    }

    private func row(_ candidate: VehicleCandidate) -> some View {
        HStack(spacing: 10) {
            RouteBullet(label: candidate.line, color: candidate.color, textColor: candidate.textColor, size: .md)
            Text(verbatim: TripDisplay.clock(Date(timeIntervalSince1970: candidate.departureMs / 1000), locale: locale))
                .font(.body.weight(.semibold)).monospacedDigit()
            if let headsign = candidate.headsign {
                Text(verbatim: headsign).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
        }
        .frame(minHeight: 44)
        .padding(.horizontal, 16)
        .contentShape(.rect)
    }
}
