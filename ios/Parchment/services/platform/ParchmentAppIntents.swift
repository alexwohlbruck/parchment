import AppIntents
import ParchmentKit

struct ParchmentAppIntents: AppIntentsPackage {
    static var includedPackages: [any AppIntentsPackage.Type] { [ParchmentKitIntents.self] }
}
