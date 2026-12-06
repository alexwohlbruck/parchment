import Foundation

/// The languages the app ships, named in themselves.
enum AppLanguage: String, CaseIterable {
    case english = "en-US"
    case spanish = "es-ES"

    var name: String {
        switch self {
        case .english: "English"
        case .spanish: "Español"
        }
    }

    static var current: AppLanguage {
        Bundle.main.preferredLocalizations.first?.hasPrefix("es") == true ? .spanish : .english
    }
}
