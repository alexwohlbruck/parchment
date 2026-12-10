import Foundation
import ParchmentKit

/// `UserVehicle` (`UserVehicleDto` on the server): a car or bike the user owns, and where they left it.
nonisolated struct UserVehicle: Codable, Identifiable, Equatable, Sendable {
    var id: String
    var type: String
    var energyType: String?
    var name: String?
    var isActive: Bool
    var lastKnownLocation: Coordinates?
    var locationSource: String?
    var locationUpdatedAt: String?
    var createdAt: String?
    var updatedAt: String?
}
