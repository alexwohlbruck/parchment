import type { PlaceGroup } from './place-groups'

type CuisineGroupSpec = Pick<PlaceGroup, 'nameKey' | 'icon' | 'aliases'> & {
  cuisines: string[]
  members?: PlaceGroup['members']
}

/**
 * Barrelman files every listed cuisine as its own category, so a cuisine group
 * finds restaurants, fast food and bars serving it, including `sushi;asian`,
 * which a preset's exact cuisine=sushi tag filter misses.
 */
const cuisineGroup = ({ cuisines, members = [], ...spec }: CuisineGroupSpec): PlaceGroup => ({
  id: `group/${cuisines[0]}`,
  category: 'food_and_drink',
  members: [...members, ...cuisines.map((cuisine) => ({ cuisine }))],
  ...spec,
})

const CUISINES: CuisineGroupSpec[] = [
  {
    nameKey: 'pizza', icon: 'Pizza', cuisines: ['pizza'],
    aliases: ['pizzeria', 'pizza place', 'pizza shop', 'slice', 'pizza delivery'],
  },
  {
    nameKey: 'coffee', icon: 'Coffee', cuisines: ['coffee_shop'],
    members: ['amenity/cafe', { 'drink:coffee': 'yes' }],
    aliases: ['coffee shop', 'espresso', 'latte', 'cappuccino'],
  },
  { nameKey: 'burgers', icon: 'Beef', cuisines: ['burger'], aliases: ['burger', 'hamburger', 'cheeseburger'] },
  { nameKey: 'sushi', icon: 'Fish', cuisines: ['sushi'], aliases: ['sushi bar', 'sashimi', 'maki'] },
  { nameKey: 'chicken', icon: 'Drumstick', cuisines: ['chicken'], aliases: ['fried chicken', 'rotisserie chicken'] },
  { nameKey: 'wings', icon: 'Drumstick', cuisines: ['wings'], aliases: ['chicken wings', 'buffalo wings'] },
  {
    nameKey: 'mexican', icon: 'Utensils', cuisines: ['mexican', 'tacos', 'tex-mex', 'burrito'],
    aliases: ['mexican', 'tacos', 'taco', 'taqueria', 'burrito', 'burritos', 'tex mex'],
  },
  { nameKey: 'sandwiches', icon: 'Sandwich', cuisines: ['sandwich'], aliases: ['sandwich', 'subs', 'hoagie', 'sub shop'] },
  { nameKey: 'chinese', icon: 'Soup', cuisines: ['chinese'], aliases: ['chinese', 'dim sum', 'dumplings'] },
  { nameKey: 'thai', icon: 'Soup', cuisines: ['thai'], aliases: ['thai', 'pad thai'] },
  { nameKey: 'indian', icon: 'Utensils', cuisines: ['indian'], aliases: ['indian', 'curry'] },
  {
    nameKey: 'japanese', icon: 'Fish', cuisines: ['japanese', 'sushi', 'ramen'],
    aliases: ['japanese'],
  },
  { nameKey: 'korean', icon: 'Utensils', cuisines: ['korean'], aliases: ['korean', 'korean bbq'] },
  { nameKey: 'vietnamese', icon: 'Soup', cuisines: ['vietnamese'], aliases: ['vietnamese', 'pho', 'banh mi'] },
  { nameKey: 'italian', icon: 'Utensils', cuisines: ['italian', 'pasta'], aliases: ['italian', 'pasta'] },
  { nameKey: 'greek', icon: 'Utensils', cuisines: ['greek'], aliases: ['greek', 'gyro', 'gyros', 'souvlaki'] },
  { nameKey: 'french', icon: 'Utensils', cuisines: ['french'], aliases: ['french', 'bistro', 'brasserie'] },
  {
    nameKey: 'noodles', icon: 'Soup', cuisines: ['noodle', 'ramen'],
    aliases: ['noodle', 'ramen', 'udon', 'noodle bar'],
  },
  {
    nameKey: 'barbecue', icon: 'Flame', cuisines: ['barbecue'],
    aliases: ['bbq', 'barbeque', 'smokehouse', 'brisket', 'bbq restaurant'],
  },
  {
    nameKey: 'kebab', icon: 'Utensils', cuisines: ['kebab', 'shawarma'],
    aliases: ['kebabs', 'kabob', 'doner', 'döner', 'shawarma'],
  },
  { nameKey: 'steakhouse', icon: 'Beef', cuisines: ['steak_house'], aliases: ['steak', 'steakhouse', 'steak house'] },
  { nameKey: 'seafood', icon: 'Fish', cuisines: ['seafood', 'fish'], aliases: ['fish', 'oysters', 'crab', 'lobster'] },
  {
    nameKey: 'breakfast', icon: 'EggFried', cuisines: ['breakfast', 'brunch', 'pancake'],
    aliases: ['brunch', 'pancakes', 'breakfast place', 'diner breakfast'],
  },
  { nameKey: 'bagels', icon: 'Torus', cuisines: ['bagel'], aliases: ['bagel', 'bagel shop'] },
  { nameKey: 'donuts', icon: 'Donut', cuisines: ['donut'], aliases: ['donut', 'doughnut', 'doughnuts', 'donut shop'] },
  { nameKey: 'bubbleTea', icon: 'CupSoda', cuisines: ['bubble_tea'], aliases: ['boba', 'milk tea', 'boba tea', 'tapioca tea'] },
  { nameKey: 'juice', icon: 'Citrus', cuisines: ['juice', 'smoothie'], aliases: ['juice bar', 'smoothie', 'smoothies'] },
  {
    nameKey: 'dessert', icon: 'CakeSlice', cuisines: ['dessert', 'cake', 'crepe'],
    members: ['amenity/ice_cream'],
    aliases: ['desserts', 'sweets', 'cake', 'cakes', 'crepes', 'something sweet'],
  },
]

export const CUISINE_GROUPS: PlaceGroup[] = CUISINES.map(cuisineGroup)
