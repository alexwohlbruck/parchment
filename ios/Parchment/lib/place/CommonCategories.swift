/// Port of `web/src/lib/place/common-categories.ts`: the browse shortcuts an empty search shows, most useful first.
nonisolated struct CommonCategory: Equatable, Sendable {
    var id: String
    var labelKey: String
    /// A Lucide glyph.
    var icon: String
    /// The palette category the icon is coloured by.
    var category: String

    init(_ id: String, _ name: String, icon: String, category: String) {
        self.id = id
        labelKey = "palette.commands.search.commonCategories.\(name)"
        self.icon = icon
        self.category = category
    }
}

nonisolated enum CommonCategories {
    static let all: [CommonCategory] = [
        .init("amenity/restaurant", "restaurants", icon: "Utensils", category: "food_and_drink"),
        .init("amenity/cafe", "coffee", icon: "Coffee", category: "food_and_drink"),
        .init("amenity/fuel", "gas", icon: "Fuel", category: "commercial_services"),
        .init("shop/supermarket", "groceries", icon: "ShoppingCart", category: "store"),
        .init("amenity/fast_food", "fastFood", icon: "Sandwich", category: "food_and_drink"),
        .init("amenity/parking", "parking", icon: "SquareParking", category: "commercial_services"),
        .init("amenity/pharmacy", "pharmacy", icon: "Pill", category: "medical"),
        .init("tourism/hotel", "hotels", icon: "Hotel", category: "commercial_services"),
        .init("amenity/atm", "atms", icon: "Banknote", category: "commercial_services"),
        .init("amenity/bar", "bars", icon: "Beer", category: "food_and_drink"),
        .init("group/restrooms", "restrooms", icon: "Toilet", category: "commercial_services"),
        .init("amenity/bank", "banks", icon: "Landmark", category: "commercial_services"),
        .init("leisure/park", "parks", icon: "Trees", category: "park"),
        .init("shop/convenience", "convenience", icon: "Store", category: "store"),
        .init("amenity/hospital", "hospitals", icon: "Cross", category: "medical"),
        .init("shop/mall", "shoppingMalls", icon: "ShoppingBag", category: "store"),
        .init("shop/bakery", "bakeries", icon: "Croissant", category: "food_and_drink"),
        .init("amenity/charging_station", "evCharging", icon: "BatteryCharging", category: "commercial_services"),
        .init("power/outlet", "powerOutlets", icon: "PlugZap", category: "commercial_services"),
        .init("public_transport/platform", "transitStops", icon: "Bus", category: "commercial_services"),
        .init("railway/station", "trainStations", icon: "TrainFront", category: "commercial_services"),
        .init("leisure/fitness_centre", "gyms", icon: "Dumbbell", category: "sport_and_leisure"),
        .init("amenity/place_of_worship", "placesOfWorship", icon: "Church", category: "default"),
        .init("amenity/school", "schools", icon: "GraduationCap", category: "education"),
        .init("amenity/ice_cream", "iceCream", icon: "IceCreamCone", category: "food_and_drink"),
        .init("shop/clothes", "clothing", icon: "Shirt", category: "store"),
        .init("amenity/post_office", "postOffices", icon: "Mail", category: "commercial_services"),
        .init("amenity/doctors", "doctors", icon: "Stethoscope", category: "medical"),
        .init("amenity/cinema", "cinemas", icon: "Clapperboard", category: "arts_and_entertainment"),
        .init("shop/car_repair", "autoRepair", icon: "Wrench", category: "commercial_services"),
        .init("shop/alcohol", "liquorStores", icon: "Wine", category: "store"),
        .init("tourism/attraction", "attractions", icon: "FerrisWheel", category: "arts_and_entertainment"),
        .init("shop/hardware", "hardware", icon: "Hammer", category: "store"),
        .init("amenity/bicycle_parking", "bikeParking", icon: "Bike", category: "commercial_services"),
        .init("amenity/library", "libraries", icon: "Library", category: "education"),
        .init("amenity/dentist", "dentists", icon: "Smile", category: "medical"),
        .init("amenity/clinic", "urgentCare", icon: "BriefcaseMedical", category: "medical"),
        .init("shop/beauty", "beautySalons", icon: "Sparkles", category: "commercial_services"),
        .init("shop/laundry", "laundry", icon: "WashingMachine", category: "commercial_services"),
        .init("amenity/car_wash", "carWash", icon: "SprayCan", category: "commercial_services"),
        .init("amenity/car_rental", "carRental", icon: "Car", category: "commercial_services"),
        .init("aeroway/aerodrome", "airports", icon: "Plane", category: "commercial_services"),
        .init("leisure/dog_park", "dogParks", icon: "Dog", category: "sport_and_leisure"),
        .init("amenity/childcare", "childcare", icon: "Baby", category: "education"),
        .init("shop/pet", "petStores", icon: "Bone", category: "store"),
        .init("amenity/marketplace", "farmersMarkets", icon: "Carrot", category: "store"),
        .init("internet_access/wlan", "wifi", icon: "Wifi", category: "commercial_services"),
        .init("tourism/museum", "museums", icon: "Amphora", category: "arts_and_entertainment"),
        .init("shop/hairdresser", "hairSalons", icon: "Scissors", category: "commercial_services"),
        .init("leisure/playground", "playgrounds", icon: "ToyBrick", category: "park"),
        .init("amenity/drinking_water", "drinkingWater", icon: "GlassWater", category: "park"),
        .init("amenity/veterinary", "veterinarians", icon: "PawPrint", category: "medical"),
        .init("amenity/theatre", "theatres", icon: "Drama", category: "arts_and_entertainment"),
        .init("amenity/police", "police", icon: "Shield", category: "default"),
        .init("amenity/bench", "benches", icon: "Armchair", category: "park"),
        .init("amenity/recycling", "recycling", icon: "Recycle", category: "default"),
        .init("amenity/waste_basket", "trashCans", icon: "Trash2", category: "default"),
        .init("leisure/picnic_table", "picnicTables", icon: "Table", category: "park"),
        .init("tourism/picnic_site", "picnicAreas", icon: "ShoppingBasket", category: "park"),
        .init("amenity/fountain", "fountains", icon: "Droplets", category: "park"),
        .init("amenity/shower", "showers", icon: "ShowerHead", category: "commercial_services"),
        .init("amenity/public_bookcase", "publicBookcases", icon: "BookOpen", category: "education"),
        .init("leisure/fitness_station", "outdoorGyms", icon: "Weight", category: "sport_and_leisure"),
        .init("amenity/bicycle_repair_station", "bikeRepair", icon: "Bolt", category: "sport_and_leisure"),
        .init("amenity/shelter", "shelters", icon: "TentTree", category: "park"),
        .init("amenity/post_box", "postBoxes", icon: "Inbox", category: "commercial_services"),
        .init("emergency/defibrillator", "defibrillators", icon: "HeartPulse", category: "medical"),
        .init("tourism/artwork", "publicArt", icon: "Palette", category: "arts_and_entertainment"),
        .init("tourism/viewpoint", "viewpoints", icon: "Binoculars", category: "arts_and_entertainment"),
        .init("leisure/nature_reserve", "natureReserves", icon: "TreePine", category: "park"),
        .init("natural/beach", "beaches", icon: "Umbrella", category: "park"),
    ]

    static func category(id: String) -> CommonCategory? {
        all.first { $0.id == id }
    }
}
