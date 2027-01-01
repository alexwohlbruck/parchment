import ParchmentKit
import SwiftUI

/// `NoteComment.vue`: a comment with its author and time, or a wordless resolve or reactivate as a caption between
/// hairlines.
struct NoteCommentRow: View {
    let comment: OsmNoteComment

    private let account = OsmAccountService.shared

    private var name: String { comment.user?.nilIfEmpty ?? t("notes.anonymous") }

    private var profileURL: URL? {
        comment.user.flatMap { $0.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) }
            .flatMap { URL(string: "https://www.openstreetmap.org/user/\($0)") }
    }

    var body: some View {
        if comment.isBareAction {
            HStack(spacing: 8) {
                line
                Text(verbatim: "\(name) \(t(comment.action == "closed" ? "notes.actionClosed" : "notes.actionReopened"))")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .layoutPriority(1)
                line
            }
            .padding(.vertical, 2)
        } else {
            HStack(alignment: .top, spacing: 10) {
                avatar
                VStack(alignment: .leading, spacing: 2) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        author
                        if let date = comment.parsedDate {
                            Text(date, format: .dateTime.year().month(.abbreviated).day().hour().minute())
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    }
                    if let text = comment.text?.nilIfEmpty {
                        Text(verbatim: text).font(.subheadline).fixedSize(horizontal: false, vertical: true).textSelection(.enabled)
                    }
                }
                Spacer(minLength: 0)
            }
            .accessibilityElement(children: .combine)
        }
    }

    private var line: some View { Rectangle().fill(.separator).frame(minWidth: 16, maxHeight: 1 / UIScreen.main.scale) }

    @ViewBuilder private var author: some View {
        if let profileURL {
            Link(destination: profileURL) { Text(verbatim: name).font(.subheadline.weight(.semibold)) }.tint(.primary)
        } else {
            Text(verbatim: name).font(.subheadline.weight(.semibold))
        }
    }

    @ViewBuilder private var avatar: some View {
        let own = comment.user != nil && comment.user == account.displayName
        Group {
            if own, let url = account.avatarURL {
                AsyncImage(url: url) { $0.resizable().scaledToFill() } placeholder: { initial }
            } else {
                initial
            }
        }
        .frame(width: 24, height: 24)
        .clipShape(Circle())
        .accessibilityHidden(true)
    }

    private var initial: some View {
        Text(verbatim: String(name.prefix(1)).uppercased())
            .font(.caption2.weight(.semibold))
            .foregroundStyle(.secondary)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(.fill.secondary)
    }
}

/// The speech-bubble disc that heads a note, with a green check once it's resolved.
struct NoteBadgeIcon: View {
    var closed = false
    var size: CGFloat = 28

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            Image(systemName: "text.bubble.fill")
                .font(.system(size: size * 0.45, weight: .semibold))
                .foregroundStyle(Theme.primaryForeground)
                .frame(width: size, height: size)
                .background(Theme.primary, in: Circle())
            if closed {
                Image(systemName: "checkmark.circle.fill")
                    .symbolRenderingMode(.palette)
                    .foregroundStyle(.white, .green)
                    .font(.system(size: size * 0.42))
                    .offset(x: 3, y: 3)
            }
        }
        .accessibilityHidden(true)
    }
}
