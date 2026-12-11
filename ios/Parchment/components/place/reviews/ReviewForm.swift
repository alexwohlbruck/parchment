import SwiftUI

/// `ReviewForm.vue`: whole stars, an opinion and a nickname; Mangrove stores the stars as 0–100.
struct ReviewForm: View {
    let review: OwnReview?
    let saving: Bool
    let onSave: (ReviewInput) -> Void
    let onDelete: () -> Void
    let onCancel: () -> Void

    @State private var stars: Int
    @State private var opinion: String
    @State private var nickname: String
    @State private var confirmingDelete = false
    @FocusState private var typing: Bool

    init(review: OwnReview?, defaultNickname: String?, saving: Bool, onSave: @escaping (ReviewInput) -> Void,
         onDelete: @escaping () -> Void, onCancel: @escaping () -> Void) {
        self.review = review
        self.saving = saving
        self.onSave = onSave
        self.onDelete = onDelete
        self.onCancel = onCancel
        _stars = State(initialValue: review.map { Int((Double($0.rating) / 20).rounded()) } ?? 0)
        _opinion = State(initialValue: review?.opinion ?? "")
        _nickname = State(initialValue: review?.nickname ?? defaultNickname ?? "")
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            StarPicker(stars: $stars)
            TextField("place.reviews.form.opinion", text: $opinion.max(4000), axis: .vertical)
                .focused($typing)
                .lineLimit(4...10)
                .padding(10)
                .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 10, style: .continuous))
            TextField("place.reviews.form.nickname", text: $nickname.max(80))
                .focused($typing)
                .textContentType(.nickname)
                .padding(10)
                .frame(minHeight: 44)
                .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 10, style: .continuous))
            Text("place.reviews.form.publicNotice").font(.footnote).foregroundStyle(.secondary)
            HStack(spacing: 12) {
                Button {
                    typing = false
                    onSave(ReviewInput(rating: stars * 20, opinion: opinion, nickname: nickname))
                } label: {
                    Text(review == nil ? "place.reviews.form.post" : "place.reviews.form.update").frame(minHeight: 32)
                }
                .buttonStyle(.borderedProminent)
                .disabled(stars == 0 || saving)
                Button("general.cancel", action: onCancel)
                Spacer()
                if review != nil {
                    Button("place.reviews.form.delete", role: .destructive) { confirmingDelete = true }
                        .disabled(saving)
                        .confirmationDialog(Text("place.reviews.form.delete"), isPresented: $confirmingDelete) {
                            Button("place.reviews.form.delete", role: .destructive, action: onDelete)
                        }
                }
            }
        }
        .padding(.vertical, 8)
    }
}

/// Five tappable stars, adjustable with VoiceOver.
private struct StarPicker: View {
    @Binding var stars: Int

    var body: some View {
        HStack(spacing: 6) {
            ForEach(1...5, id: \.self) { star in
                Button { stars = star } label: {
                    Image(systemName: star <= stars ? "star.fill" : "star")
                        .font(.title2)
                        .foregroundStyle(star <= stars ? AnyShapeStyle(.orange) : AnyShapeStyle(.tertiary))
                        .frame(width: 44, height: 44)
                        .contentShape(.rect)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.leading, -10)
        .sensoryFeedback(.selection, trigger: stars)
        .accessibilityElement()
        .accessibilityValue(Text(verbatim: "\(stars) / 5"))
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: stars = min(5, stars + 1)
            case .decrement: stars = max(1, stars - 1)
            @unknown default: break
            }
        }
    }
}

private extension Binding where Value == String {
    /// Cuts text past `limit` characters as it's typed, as an input's `maxlength`.
    func max(_ limit: Int) -> Binding<String> {
        Binding(get: { wrappedValue }, set: { wrappedValue = String($0.prefix(limit)) })
    }
}
