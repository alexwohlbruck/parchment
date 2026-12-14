import AuthenticationServices
import ParchmentKit
import SwiftUI

/// The Reviews tab, as `ReviewsSection.vue` with `expanded`: the reviews, and writing one on Mangrove.
struct ReviewsSection: View {
    let place: Place
    /// Refetches the place once a review is posted, changed or deleted, so the list catches up.
    var onChanged: () async -> Void = {}

    @State private var model = MangroveReviewModel()
    @State private var editing = false
    @Environment(\.locale) private var locale
    @Environment(\.openInApp) private var openInApp
    @Environment(\.webAuthenticationSession) private var webAuthenticationSession

    private var canReview: Bool { MangroveReviewModel.canReview(place) }

    /// The person's own review shows apart, so it leaves the list.
    private var reviews: [AttributedValue<Review>] {
        place.reviews.filter { $0.value.id != model.ownReview?.signature && !BlocksStore.shared.isHidden(.review($0, placeId: place.id, placeName: nil)) }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader(title: "place.reviews.title")
            PlaceSection {
                summary
                if editing {
                    ReviewForm(review: model.ownReview, defaultNickname: model.accountName, saving: model.saving || model.pending != nil,
                               onSave: { input in act({ await model.save(input) }, success: { $0 ? "place.reviews.form.updated" : "place.reviews.form.posted" }) },
                               onDelete: { act({ await model.remove() }, success: { _ in "place.reviews.form.deleted" }) },
                               onCancel: stopEditing)
                    if model.pending != nil {
                        MangroveSignIn(waiting: model.signingIn, onSignIn: signIn, onCancel: model.cancelPending)
                    }
                } else if let own = model.ownReview {
                    ownReviewView(own)
                } else if canReview {
                    Button { editing = true } label: {
                        Label("place.reviews.write", systemImage: "square.and.pencil")
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                            .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(.tint)
                }
                if reviews.isEmpty && model.ownReview == nil {
                    Text("place.reviews.empty").foregroundStyle(.secondary).frame(minHeight: 44)
                }
                ForEach(Array(reviews.enumerated()), id: \.offset) { _, review in
                    reviewView(review).padding(.vertical, 4)
                }
                if !canReview, let mangrove = SafeHref.url(place.sources.first { $0.id == "mangrove" }?.url) {
                    Button { openInApp(mangrove) } label: {
                        Label("place.reviews.writeOnMangrove", systemImage: "square.and.pencil")
                            .foregroundStyle(.tint)
                            .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .task(id: place.id) { await model.refresh(place) }
    }

    private func ownReviewView(_ own: OwnReview) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                StarRating(rating: Double(own.rating) / 100, size: 12)
                Text("place.reviews.yours").fontWeight(.medium)
                Spacer()
                Button("place.reviews.form.edit", systemImage: "pencil") { editing = true }
                    .labelStyle(.titleAndIcon)
                    .buttonStyle(.borderless)
                    .frame(minHeight: 44)
            }
            .font(.caption)
            if !own.opinion.isEmpty { Text(verbatim: own.opinion) }
        }
        .padding(.vertical, 4)
    }

    /// Runs a review change and says how it went; one waiting on a sign-in shows the sign-in panel instead.
    private func act(_ action: @escaping () async -> MangroveReviewModel.Outcome, success: @escaping (_ isEdit: Bool) -> String) {
        let isEdit = model.ownReview != nil
        Task { report(await action(), success: t(success(isEdit))) }
    }

    private func report(_ outcome: MangroveReviewModel.Outcome?, success: String) {
        switch outcome {
        case .done:
            editing = false
            BannerStore.shared.show(success)
            Task { await onChanged() }
        case .expired: BannerStore.shared.show(t("place.reviews.signIn.expired"), systemImage: "person.crop.circle.badge.exclamationmark")
        case .failed: BannerStore.shared.show(t("place.reviews.form.failed"), systemImage: "exclamationmark.triangle.fill")
        case .needsSignIn, nil: break
        }
    }

    private func signIn(_ provider: MangroveProvider) {
        let isEdit = model.ownReview != nil
        Task {
            let waiting = model.pending != nil
            let outcome = await model.signIn(provider, session: webAuthenticationSession)
            if outcome == .failed && waiting && model.pending != nil {
                BannerStore.shared.show(t("place.reviews.signIn.failed"), systemImage: "exclamationmark.triangle.fill")
            } else {
                report(outcome, success: t(isEdit ? "place.reviews.form.updated" : "place.reviews.form.posted"))
            }
        }
    }

    private func stopEditing() {
        model.cancelPending()
        editing = false
    }

    @ViewBuilder
    private var summary: some View {
        if let rating = place.ratings?.rating.value {
            HStack(spacing: 12) {
                Text((rating * 5).formatted(.number.precision(.fractionLength(1)).locale(locale)))
                    .font(.largeTitle.bold())
                    .fontDesign(.rounded)
                    .monospacedDigit()
                VStack(alignment: .leading, spacing: 2) {
                    StarRating(rating: rating)
                    if let count = place.ratings?.reviewCount?.value, count > 0 {
                        Text(verbatim: t("place.reviews.ratings", count: Int(count)))
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
    }

    private func reviewView(_ review: AttributedValue<Review>) -> some View {
        let value = review.value
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                if let rating = value.rating { StarRating(rating: rating, size: 12) }
                if let author = value.authorName { Text(verbatim: author).fontWeight(.medium) }
                Spacer(minLength: 0)
                ContentActionsMenu(target: .review(review, placeId: place.id, placeName: place.name?.value),
                                   reportTitle: String(localized: "moderation.reportReview"))
            }
            .font(.caption)
            Text(verbatim: value.text)
            HStack(spacing: 8) {
                if let source = place.sources.first(where: { $0.id == review.sourceId })?.name { Text(verbatim: source) }
                if let date = value.createdAt.flatMap(Self.date) {
                    Text(date, format: .relative(presentation: .named).locale(locale))
                }
                if let helpful = value.helpfulCount, helpful > 0 {
                    HStack(spacing: 4) {
                        Image(systemName: "hand.thumbsup")
                        Text(Int(helpful), format: .number.locale(locale))
                    }
                }
            }
            .font(.footnote)
            .foregroundStyle(.secondary)
        }
    }

    private static func date(_ text: String) -> Date? {
        (try? Date(text, strategy: .iso8601))
            ?? (try? Date(text, strategy: Date.ISO8601FormatStyle(includingFractionalSeconds: true)))
            ?? (try? Date(text, strategy: .iso8601.year().month().day()))
    }
}
