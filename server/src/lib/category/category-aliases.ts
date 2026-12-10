/**
 * Custom aliases for common colloquial / alternative names not in the iD schema.
 * Handles plurals, regional spellings, abbreviations, and consumer slang.
 */
export const CUSTOM_ALIASES: Record<string, string[]> = {
  // Cycling
  'amenity/bicycle_parking':  ['bike rack', 'bike racks', 'bike stand', 'bike lock', 'cycle rack', 'bicycle stand', 'bicycle rack', 'cycle parking'],
  'amenity/bicycle_repair_station': ['bike repair', 'bike fix', 'bicycle fix', 'bike tool station', 'bike pump', 'bike repair stand', 'bicycle repair stand', 'repair stand', 'bike tools'],
  'amenity/bicycle_rental':   ['bike hire', 'bike share', 'bikeshare', 'cycle hire'],
  'shop/bicycle':             ['bike shop', 'bike store', 'cycle shop', 'cycling store'],

  // Water / hydration
  'amenity/drinking_water':   ['water fountain', 'drinking fountain', 'water tap', 'water spigot', 'hydration station', 'fountain', 'water'],
  'amenity/fountain':         ['water feature', 'decorative fountain', 'splash fountain', 'water fountain'],
  'amenity/water_point':      ['water station', 'water tap', 'water refill'],

  // Food & drink
  'amenity/cafe':             ['coffee shop', 'coffeehouse', 'coffee house', 'espresso bar', 'coffee bar', 'tea shop'],
  'amenity/fast_food':        ['fast food', 'quick service', 'takeaway', 'takeout', 'drive through'],
  'amenity/bar':              ['pub', 'tavern', 'saloon', 'drinkery', 'cocktail bar', 'sports bar'],
  'amenity/restaurant':       ['eatery', 'diner', 'dining', 'place to eat'],
  'amenity/food_court':       ['food hall', 'food court'],
  'shop/supermarket':         ['grocery store', 'grocery', 'food store', 'market', 'grocer', 'food market'],
  'shop/convenience':         ['corner store', 'corner shop', 'bodega', 'mini mart', 'convenience store'],
  'shop/bakery':              ['bread shop', 'pastry shop', 'patisserie'],
  'shop/alcohol':             ['liquor store', 'off licence', 'bottle shop', 'beer store', 'wine shop'],
  'amenity/ice_cream':        ['gelato', 'ice cream shop', 'soft serve', 'frozen yogurt', 'froyo'],

  // Health & services
  'amenity/pharmacy':         ['drugstore', 'chemist', 'drug store', 'apothecary', 'medicine'],
  'amenity/hospital':         ['emergency room', 'ER', 'A&E', 'medical center', 'medical centre'],
  'amenity/clinic':           ['urgent care', 'walk-in clinic', 'medical office', 'doctor office'],
  'amenity/dentist':          ['dental office', 'dental clinic', 'tooth doctor'],
  'amenity/veterinary':       ['vet', 'animal hospital', 'pet clinic', 'animal clinic'],

  // Money & banking
  'amenity/atm':              ['cash machine', 'cashpoint', 'ATM machine', 'money machine', 'cash dispenser'],
  'amenity/bank':             ['bank branch', 'financial institution', 'credit union'],
  'amenity/bureau_de_change': ['currency exchange', 'money exchange', 'forex'],

  // Transport
  'amenity/luggage_locker':   ['luggage storage', 'left luggage', 'bag storage', 'baggage storage'],
  'amenity/parking':          ['car park', 'parking lot', 'parking garage', 'parking deck', 'garage'],
  'amenity/fuel':             ['gas station', 'petrol station', 'filling station', 'service station', 'gas'],
  'amenity/bus_stop':         ['bus shelter', 'transit stop', 'coach stop'],
  'amenity/taxi':             ['cab stand', 'cab rank', 'taxi stand', 'rideshare', 'uber'],
  'amenity/car_rental':       ['car hire', 'auto rental', 'rent a car'],
  'amenity/car_wash':         ['auto wash', 'auto detailing', 'car detailing'],
  'amenity/charging_station': ['EV charger', 'electric vehicle charger', 'tesla supercharger', 'ev charging'],

  // Facilities / amenities
  'amenity/toilets':          ['bathroom', 'restroom', 'WC', 'lavatory', 'loo', 'public toilet', 'washroom'],
  'amenity/bench':            ['seat', 'seating', 'park bench', 'rest area'],
  'amenity/waste_basket':     ['trash can', 'rubbish bin', 'garbage can', 'litter bin', 'waste bin'],
  'amenity/recycling':        ['recycle bin', 'recycling bin', 'recycle', 'blue bin'],
  'amenity/post_box':         ['mailbox', 'mail box', 'letter box', 'post office box'],
  'amenity/post_office':      ['mail office', 'postal office', 'USPS', 'Royal Mail'],

  // Shopping
  'amenity/marketplace':      ['farmers market', "farmer's market", 'market', 'open-air market', 'street market'],
  'shop/mall':                ['shopping mall', 'shopping center', 'shopping centre', 'plaza', 'outlet mall'],
  'shop/clothes':             ['clothing store', 'apparel store', 'fashion store', 'boutique'],
  'shop/shoes':               ['shoe store', 'footwear', 'sneaker store', 'boot store'],
  'shop/electronics':         ['tech store', 'gadget store', 'computer store', 'electronics shop'],
  'shop/hardware':            ['hardware store', 'home improvement', 'tool store', 'DIY store'],
  'shop/hairdresser':         ['hair salon', 'barber', 'barbershop', 'salon', 'hair stylist'],
  'shop/beauty':              ['beauty salon', 'nail salon', 'spa salon'],
  'shop/pet':                 ['pet store', 'pet shop', 'animal store'],

  // Recreation
  'leisure/park':             ['public park', 'green space', 'city park', 'garden', 'gardens'],
  'leisure/playground':       ['kids playground', 'play area', 'jungle gym', 'playpark'],
  'leisure/swimming_pool':    ['pool', 'public pool', 'lap pool', 'outdoor pool', 'indoor pool'],
  'leisure/fitness_centre':   ['gym', 'fitness club', 'health club', 'workout', 'CrossFit', 'exercise'],
  'leisure/sports_centre':    ['sports center', 'sports complex', 'recreation center', 'rec center'],
  'leisure/dog_park':         ['off leash area', 'dog run', 'off-leash park'],
  'leisure/fitness_station':  ['outdoor gym', 'exercise station', 'workout station', 'calisthenics', 'pull up bar'],
  'leisure/picnic_table':     ['picnic area', 'picnic spot', 'picnic bench'],
  'leisure/golf_course':      ['golf club', 'golf links', 'driving range'],
  'leisure/stadium':          ['arena', 'sports stadium', 'ballpark', 'amphitheater'],
  'amenity/theatre':          ['theater', 'playhouse', 'performing arts'],
  'amenity/cinema':           ['movie theater', 'movies', 'film theater', 'multiplex', 'movie house'],

  // Education
  'amenity/school':           ['elementary school', 'middle school', 'high school', 'K-12', 'academy'],
  'amenity/university':       ['college', 'uni', 'campus', 'higher education'],
  'amenity/library':          ['public library', 'book library', 'lending library'],

  // Lodging
  'tourism/hotel':            ['inn', 'motel', 'lodge', 'accommodation', 'stay', 'lodging'],
  'tourism/hostel':           ['backpacker hostel', 'cheap accommodation', 'dormitory'],
  'tourism/camp_site':        ['campground', 'camping', 'RV park', 'tent site'],

  // Tourism / attractions
  'tourism/museum':           ['art museum', 'history museum', 'science museum', 'exhibit', 'exhibits'],
  'tourism/attraction':       ['tourist attraction', 'landmark', 'point of interest', 'sight', 'sightseeing'],
  'tourism/viewpoint':        ['scenic overlook', 'observation point', 'panoramic view', 'lookout'],
  'historic/monument':        ['memorial', 'statue', 'obelisk', 'historic monument'],

  // Nature
  'natural/beach':            ['sandy beach', 'swimming beach', 'seaside', 'waterfront'],
  'natural/waterfall':        ['falls', 'cascade', 'water falls'],
  'natural/peak':             ['mountain top', 'summit', 'hilltop'],

  // Places
  'place/neighbourhood':      ['neighborhood', 'hood', 'district', 'area'],
  'office/government':        ['government office', 'government building', 'city hall', 'municipal'],
}

/**
 * Categories barrelman derives that the iD schema has no preset for, so they
 * would otherwise never match a search. `power/outlet` is barrelman's umbrella
 * for every place with a public power outlet: individual sockets, device
 * charging stations, power supply cabinets, and venues such as cafes tagged
 * `power_supply` or with a household or USB `socket:*`. Browsing it sends
 * `categories: ['power/outlet']` like any other category.
 *
 * "charger" alone is left out: it should keep finding EV charging.
 */
export const DERIVED_CATEGORIES: Array<{ id: string; name: string; icon: string; tags: Record<string, string>; aliases: string[] }> = [
  {
    id: 'power/outlet',
    name: 'Power Outlet',
    icon: 'PlugZap',
    tags: { power: 'outlet' },
    aliases: [
      'power outlets', 'outlet', 'electrical outlet', 'power socket', 'wall socket',
      'plug socket', 'socket', 'plug', 'phone charger', 'phone charging', 'charge phone',
      'charge my phone', 'device charging', 'laptop charging', 'usb charging', 'place to charge',
    ],
  },
]
