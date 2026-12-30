import CoreGraphics

/// Where a route opens, like the web's route `meta` and `Map.vue`'s `isBottomSheetView`.
enum RouteContainer {
    /// The map root, under the dashboard sheet.
    case dashboard
    case contentSheet
    case settingsDialog
    /// Takes the whole screen: no sheets or map controls (`meta.immersive`).
    case immersive
    /// The map with every control and sheet hidden (`meta.hideUI`).
    case hiddenUI
    /// A full-screen page outside the map, such as Not found.
    case page
}

/// How a content view shapes its sheet, from the web's route `meta.sheet` and `Map.vue`.
struct SheetMeta: Equatable {
    enum SnapPoint: Hashable {
        case height(CGFloat)
        case fraction(CGFloat)
    }

    var snapPoints: [SnapPoint] = [.height(125), .fraction(0.5), .fraction(1)]
    var dismissable = true
    /// The view measures its own peek, which replaces the first snap point once known (`dynamic-peek`).
    var measuresPeek = false

    /// Every sheet opens at its second height, as the web's `MOBILE_DEFAULT_SNAP_INDEX`.
    var initial: SnapPoint { snapPoints[1] }
}

extension AppRoute {
    var container: RouteContainer {
        switch self {
        case .map, .signin:
            .dashboard
        case .guidance, .routePreview:
            .immersive
        case .street:
            .hiddenUI
        case .oauthConsent, .linkWatch, .privacy, .terms, .deleteAccount, .notFound:
            .page
        case .settings, .account, .passkeys, .sessions, .behavior, .appearance, .satelliteImagery, .users, .userDetail, .roles, .roleDetail,
             .permissionsPage, .permissionDetail, .navigationSettings, .askSettings, .connections, .integrations,
             .systemIntegrations, .reports:
            .settingsDialog
        #if DEBUG
        case .developer:
            .settingsDialog
        #endif
        default:
            .contentSheet
        }
    }

    var sheet: SheetMeta {
        switch self {
        case .directions, .trip:
            SheetMeta(measuresPeek: true)
        // A canvas is a workspace: the map is the work, and a stray swipe mustn't close it.
        case .canvasEditor:
            SheetMeta(snapPoints: [.height(160), .fraction(0.4), .fraction(1)], dismissable: false)
        case .place, .placeProvider, .placeLocation, .placeCoords:
            SheetMeta(measuresPeek: true)
        default:
            SheetMeta()
        }
    }

    /// The settings pages leading to this one, so a deep link can go back up the tree.
    var settingsPath: [AppRoute] {
        switch self {
        case .settings: []
        case .passkeys, .sessions: [.account(), self]
        case .satelliteImagery: [.appearance(), self]
        case .userDetail, .roles, .permissionsPage: [.users, self]
        case .roleDetail: [.users, .roles, self]
        case .permissionDetail: [.users, .permissionsPage, self]
        default: [self]
        }
    }
}
