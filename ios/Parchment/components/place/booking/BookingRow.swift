import ParchmentKit
import SwiftUI

/// `BookingRow.vue`: a site's logo, its name and a detail line, opening its page in the in-app browser.
struct BookingRow<Logo: View, Detail: View, Trailing: View>: View {
    let url: String
    @ViewBuilder let logo: Logo
    let title: String
    @ViewBuilder let detail: Detail
    @ViewBuilder let trailing: Trailing

    @Environment(\.openInApp) private var openInApp

    var body: some View {
        Button {
            if let link = SafeHref.url(url) { openInApp(link) }
        } label: {
            HStack(spacing: 12) {
                logo
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: title).foregroundStyle(.primary)
                    detail.font(.footnote).foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                trailing
                Image(systemName: "arrow.up.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
            }
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }
}

extension BookingRow where Detail == EmptyView, Trailing == EmptyView {
    init(url: String, title: String, @ViewBuilder logo: () -> Logo) {
        self.init(url: url, logo: logo, title: title, detail: { EmptyView() }, trailing: { EmptyView() })
    }
}

extension BookingRow where Trailing == EmptyView {
    init(url: String, title: String, @ViewBuilder logo: () -> Logo, @ViewBuilder detail: () -> Detail) {
        self.init(url: url, logo: logo, title: title, detail: detail, trailing: { EmptyView() })
    }
}

/// `BookingRowSkeleton.vue`: a row's shape while its data loads.
struct BookingRowSkeleton: View {
    var priced = false

    var body: some View {
        HStack(spacing: 12) {
            RoundedRectangle(cornerRadius: 4).frame(width: 20, height: 20)
            VStack(alignment: .leading, spacing: 4) {
                Capsule().frame(width: 120, height: 10)
                Capsule().frame(width: 80, height: 8)
            }
            Spacer()
            if priced { Capsule().frame(width: 44, height: 12) }
        }
        .foregroundStyle(.quaternary)
        .frame(minHeight: 44)
        .accessibilityHidden(true)
    }
}

/// `BookingLogo.vue`: the brand's drawn tile, else the server's image, else a letter or symbol tile.
struct BookingLogo: View {
    var brand: BookingBrand?
    var imageURL: String?
    var systemImage: String?
    var name = ""
    var tinted = false

    private let size: CGFloat = 20

    var body: some View {
        Group {
            if let brand {
                mark(brand)
            } else if let imageURL, let url = SafeHref.url(imageURL) {
                AsyncImage(url: url) { phase in
                    if let image = phase.image { image.resizable().scaledToFit() } else { fallback }
                }
            } else {
                fallback
            }
        }
        .frame(width: size, height: size)
        .clipShape(.rect(cornerRadius: 4, style: .continuous))
        .accessibilityHidden(true)
    }

    private func mark(_ brand: BookingBrand) -> some View {
        ZStack {
            Color(uiColor: UIColor(css: CSSColor(brand.background)!))
            let foreground = Color(uiColor: UIColor(css: CSSColor(brand.foreground)!))
            if let path = brand.path {
                Path(SVGPath.cgPath(path)).fill(foreground)
            } else if let letter = brand.letter {
                Text(verbatim: letter)
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(foreground)
                    .offset(x: brand.accent == nil ? 0 : -1, y: 0.5)
            }
            if let accent = brand.accent {
                Circle().fill(Color(uiColor: UIColor(css: CSSColor(accent)!)))
                    .frame(width: 3, height: 3)
                    .position(x: 14.6, y: 13.6)
            }
        }
        .frame(width: size, height: size)
        .overlay { RoundedRectangle(cornerRadius: 4, style: .continuous).strokeBorder(.primary.opacity(0.08), lineWidth: 0.5) }
    }

    private var fallback: some View {
        ZStack {
            (tinted ? Theme.primary.opacity(0.12) : Color(.quaternarySystemFill))
            if let systemImage {
                Image(systemName: systemImage).font(.system(size: 11, weight: .medium))
            } else {
                Text(verbatim: name.prefix(1).uppercased()).font(.system(size: 10, weight: .medium))
            }
        }
        .foregroundStyle(tinted ? Theme.primary : .secondary)
    }
}
