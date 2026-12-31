import ParchmentKit
import SwiftUI

/// The About sheet (`AboutDialog.vue`): the brand, the map's credits, contributors, open source, and where to follow along.
struct AboutView: View {
    @Environment(MapStore.self) private var map
    enum Page: Hashable { case contributors, openSource, flagCredits }
    private static let endID = "end"

    @Environment(\.dismiss) private var dismiss
    @State private var mapData: [MapAttribution] = []
    @State private var path: [Page] = AboutView.launchPath

    private let links = Credits.links
    private var flagCredits: [FlagCredit] { AboutStore.shared.flagCredits }

    var body: some View {
        NavigationStack(path: $path) {
            ScrollViewReader { scroll in
            List {
                Section { AboutHeader() }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())

                Section("attribution.poweredBy") {
                    ForEach(links.poweredBy) { link in ExternalLinkRow(url: link.url) { Text(verbatim: link.name) } }
                }

                if !mapData.isEmpty {
                    Section("attribution.mapData") {
                        ForEach(mapData, id: \.self) { attribution in
                            if let url = attribution.url {
                                ExternalLinkRow(url: url) { Text(verbatim: attribution.title) }
                            } else {
                                Text(verbatim: attribution.title)
                            }
                        }
                    }
                }

                Section {
                    NavigationLink(value: Page.contributors) {
                        LabeledContent("attribution.contributors") {
                            Text(verbatim: Credits.contributors.map(\.name).formatted(.list(type: .and)))
                        }
                    }
                    NavigationLink(value: Page.openSource) {
                        LabeledContent {
                            Text(verbatim: t("attribution.openSourceCount", count: Credits.projectCount(Credits.openSource)))
                        } label: {
                            Text("attribution.openSource")
                        }
                    }
                    if !flagCredits.isEmpty {
                        NavigationLink(value: Page.flagCredits) {
                            LabeledContent {
                                Text(verbatim: t("attribution.flagCount", count: flagCredits.count))
                            } label: {
                                Text("attribution.flagCredits")
                            }
                        }
                    }
                }

                Section {
                    Link(destination: links.contribute) {
                        Label { Text("attribution.contribute") } icon: { Image("brand-openstreetmap").foregroundStyle(.primary) }
                    }
                    .tint(.primary)
                }

                Section {
                    AboutSocialLinks(links: links.social)
                } footer: {
                    madeWith
                }
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
                .id(Self.endID)
            }
            #if DEBUG
            .task { if LaunchOptions.about == "end" { try? await Task.sleep(for: .seconds(1)); scroll.scrollTo(Self.endID, anchor: .bottom) } }
            #endif
            }
            .scrollContentBackground(.hidden)
            .background { AboutBackdrop() }
            .navigationTitle("about.title")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                CloseItem { dismiss() }
            }
            .navigationDestination(for: Page.self) { page in
                switch page {
                case .contributors: ContributorsView()
                case .openSource: OpenSourceView()
                case .flagCredits: FlagCreditsView(credits: flagCredits)
                }
            }
        }
        .task { await AboutStore.shared.loadFlagCredits() }
        .onAppear {
            mapData = Credits.mapData(map.engine?.attributions ?? [], excluding: links.poweredBy)
        }
    }

    private static var launchPath: [Page] {
        #if DEBUG
        switch LaunchOptions.about {
        case "contributors": [.contributors]
        case "open-source": [.openSource]
        case "flags": [.flagCredits]
        default: []
        }
        #else
        []
        #endif
    }

    private var madeWith: some View {
        HStack(spacing: 4) {
            Text("attribution.madeWith")
            Link(destination: links.author.url) { Text(verbatim: links.author.name) }
                .fontWeight(.medium)
                .foregroundStyle(.primary)
        }
        .font(.footnote)
        .frame(maxWidth: .infinity)
        .padding(.top, 20)
    }
}

/// The mark, the name in the system serif, and the version.
private struct AboutHeader: View {
    var body: some View {
        VStack(spacing: 2) {
            Image("ParchmentLogo")
                .resizable()
                .scaledToFit()
                .frame(width: 72, height: 72)
                .foregroundStyle(.primary)
                .shadow(color: .black.opacity(0.15), radius: 8, y: 4)
                .padding(.bottom, 12)
            Text(verbatim: AppInfo.name)
                .font(.system(.largeTitle, design: .serif, weight: .semibold))
            Text(verbatim: "v\(AppInfo.version)")
                .font(.subheadline.weight(.medium))
                .monospacedDigit()
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 8)
        .padding(.bottom, 12)
        .accessibilityElement(children: .combine)
    }
}

/// The antique world map behind the header, fading into the sheet's background.
private struct AboutBackdrop: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        GeometryReader { geometry in
            Image("AboutWorldMap")
                .resizable()
                .scaledToFit()
                .frame(width: geometry.size.width * 1.4)
                .frame(width: geometry.size.width, alignment: .top)
                .foregroundStyle(.primary)
                .opacity(colorScheme == .dark ? 0.35 : 0.22)
                .mask(LinearGradient(stops: [.init(color: .black, location: 0), .init(color: .black.opacity(0.5), location: 0.45), .init(color: .clear, location: 1)],
                                     startPoint: .top, endPoint: .bottom))
                .accessibilityHidden(true)
        }
        .surfaceBackground()
        .clipped()
        .ignoresSafeArea()
    }
}

private struct AboutSocialLinks: View {
    let links: [SocialLink]

    var body: some View {
        HStack(spacing: 8) {
            ForEach(links) { link in
                Link(destination: link.url) {
                    VStack(spacing: 4) {
                        Image("brand-\(link.id)")
                            .resizable()
                            .scaledToFit()
                            .frame(width: 20, height: 20)
                        Text(verbatim: link.name)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, minHeight: 48)
                }
                .actionButton()
                .buttonBorderShape(.roundedRectangle(radius: 12))
                .tint(.primary)
            }
        }
    }
}

private struct ContributorsView: View {
    var body: some View {
        List(Credits.contributors, id: \.self) { contributor in
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: contributor.name)
                Text(verbatim: t(contributor.creditKey))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            .frame(minHeight: 44, alignment: .leading)
        }
        .navigationTitle("attribution.contributors")
    }
}

private struct OpenSourceView: View {
    var body: some View {
        List(Credits.openSource, id: \.self) { group in
            Section {
                ForEach(group.projects, id: \.self) { project in
                    ExternalLinkRow(url: project.url, detail: project.license) { Text(verbatim: project.name) }
                }
            } header: {
                if let name = group.name { Text(verbatim: name) } else { Text("attribution.openData") }
            }
        }
        .navigationTitle("attribution.openSource")
    }
}

private struct FlagCreditsView: View {
    let credits: [FlagCredit]

    var body: some View {
        List {
            Section("attribution.flagsScaled") {
                ForEach(credits) { credit in
                    VStack(alignment: .leading, spacing: 2) {
                        Link(destination: credit.source) { Text(verbatim: credit.title) }
                            .tint(.primary)
                        HStack(spacing: 4) {
                            Text(verbatim: credit.author)
                            Text(verbatim: "·")
                            Link(destination: credit.licenseUrl) { Text(verbatim: credit.license) }
                        }
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                    }
                    .buttonStyle(.borderless)
                    .frame(minHeight: 44, alignment: .leading)
                }
            }
        }
        .navigationTitle("attribution.flagCredits")
    }
}

/// A row opening a web page, in the label colour with an outward arrow rather than the tint of a bare `Link`.
private struct ExternalLinkRow<Title: View>: View {
    let url: URL
    var detail: String?
    @ViewBuilder let title: Title

    var body: some View {
        Link(destination: url) {
            HStack(spacing: 8) {
                title.foregroundStyle(.primary)
                Spacer(minLength: 8)
                if let detail {
                    Text(verbatim: detail).foregroundStyle(.secondary)
                }
                Image(systemName: "arrow.up.forward")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
        }
        .tint(.primary)
    }
}

extension View {
    /// Presents About from whichever sheet is on top, as `syncQueueSheet` does.
    func aboutSheet(when active: Bool = true) -> some View {
        sheet(isPresented: Binding(get: { active && AboutStore.shared.isOpen }, set: { if !$0 { AboutStore.shared.isOpen = false } })) {
            AboutView()
        }
    }
}
