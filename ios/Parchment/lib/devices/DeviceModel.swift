import Foundation

/// The marketing name for `utsname.machine`, as Find My names a device. iOS returns only "iPhone" for the device's
/// own name, so the model doubles as the name.
nonisolated enum DeviceModel {
    static let names: [String: String] = [
        "iPhone12,1": "iPhone 11", "iPhone12,3": "iPhone 11 Pro", "iPhone12,5": "iPhone 11 Pro Max", "iPhone12,8": "iPhone SE",
        "iPhone13,1": "iPhone 12 mini", "iPhone13,2": "iPhone 12", "iPhone13,3": "iPhone 12 Pro", "iPhone13,4": "iPhone 12 Pro Max",
        "iPhone14,2": "iPhone 13 Pro", "iPhone14,3": "iPhone 13 Pro Max", "iPhone14,4": "iPhone 13 mini", "iPhone14,5": "iPhone 13",
        "iPhone14,6": "iPhone SE", "iPhone14,7": "iPhone 14", "iPhone14,8": "iPhone 14 Plus",
        "iPhone15,2": "iPhone 14 Pro", "iPhone15,3": "iPhone 14 Pro Max", "iPhone15,4": "iPhone 15", "iPhone15,5": "iPhone 15 Plus",
        "iPhone16,1": "iPhone 15 Pro", "iPhone16,2": "iPhone 15 Pro Max",
        "iPhone17,1": "iPhone 16 Pro", "iPhone17,2": "iPhone 16 Pro Max", "iPhone17,3": "iPhone 16", "iPhone17,4": "iPhone 16 Plus",
        "iPhone17,5": "iPhone 16e",
        "iPhone18,1": "iPhone 17 Pro", "iPhone18,2": "iPhone 17 Pro Max", "iPhone18,3": "iPhone 17", "iPhone18,4": "iPhone Air",
        "iPad13,18": "iPad", "iPad13,19": "iPad", "iPad15,7": "iPad", "iPad15,8": "iPad",
        "iPad14,1": "iPad mini", "iPad14,2": "iPad mini", "iPad16,1": "iPad mini", "iPad16,2": "iPad mini",
        "iPad13,16": "iPad Air", "iPad13,17": "iPad Air", "iPad14,8": "iPad Air 11-inch", "iPad14,9": "iPad Air 11-inch",
        "iPad14,10": "iPad Air 13-inch", "iPad14,11": "iPad Air 13-inch", "iPad15,3": "iPad Air 11-inch", "iPad15,4": "iPad Air 11-inch",
        "iPad15,5": "iPad Air 13-inch", "iPad15,6": "iPad Air 13-inch",
        "iPad16,3": "iPad Pro 11-inch", "iPad16,4": "iPad Pro 11-inch", "iPad16,5": "iPad Pro 13-inch", "iPad16,6": "iPad Pro 13-inch",
        "iPad17,1": "iPad Pro 11-inch", "iPad17,2": "iPad Pro 11-inch", "iPad17,3": "iPad Pro 13-inch", "iPad17,4": "iPad Pro 13-inch",
    ]

    /// Foldables, whose crease the system may not report while they lie flat.
    static let foldables: Set<String> = ["iPhone19,4"]

    static func name(identifier: String, tablet: Bool) -> String {
        names[identifier] ?? (tablet ? "iPad" : "iPhone")
    }
}
