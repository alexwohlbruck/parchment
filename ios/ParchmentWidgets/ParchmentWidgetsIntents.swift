import AppIntents
import ParchmentKit

struct ParchmentWidgetsIntents: AppIntentsPackage {
    static var includedPackages: [any AppIntentsPackage.Type] { [ParchmentKitIntents.self] }
}
