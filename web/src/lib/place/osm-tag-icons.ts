import {
  InfoIcon,
  CreditCardIcon,
  HomeIcon,
  UmbrellaIcon,
  SunIcon,
  ShoppingBagIcon,
  LeafIcon,
  AccessibilityIcon,
  DropletIcon,
  BabyIcon,
  CalendarCheckIcon,
  RecycleIcon,
  WifiIcon,
  CigaretteIcon,
  ToiletIcon,
  FlameIcon,
  SnowflakeIcon,
  BeerIcon,
  DogIcon,
  HeartIcon,
  HandIcon,
  BotIcon,
  MusicIcon,
  WineIcon,
  CoffeeIcon,
  ArmchairIcon,
  SmartphoneIcon,
  PawPrintIcon,
  ShowerHeadIcon,
  DollarSignIcon,
} from 'lucide-vue-next'

/** A Lucide icon component (or any Vue component). */
export type IconComponent = any

// ── Icon name → component resolver ──────────────────────────────────────────

/**
 * Map of icon string names (as sent by the server in DisplayChip.icon)
 * to Lucide Vue components. Used by the frontend to render chip icons.
 */
const ICON_NAME_MAP: Record<string, IconComponent> = {
  'accessibility': AccessibilityIcon,
  'credit-card': CreditCardIcon,
  'toilet': ToiletIcon,
  'shower-head': ShowerHeadIcon,
  'baby': BabyIcon,
  'wifi': WifiIcon,
  'umbrella': UmbrellaIcon,
  'armchair': ArmchairIcon,
  'home': HomeIcon,
  'flame': FlameIcon,
  'sun': SunIcon,
  'snowflake': SnowflakeIcon,
  'cigarette': CigaretteIcon,
  'shopping-bag': ShoppingBagIcon,
  'calendar-check': CalendarCheckIcon,
  'hand': HandIcon,
  'bot': BotIcon,
  'coffee': CoffeeIcon,
  'wine': WineIcon,
  'beer': BeerIcon,
  'music': MusicIcon,
  'leaf': LeafIcon,
  'recycle': RecycleIcon,
  'droplet': DropletIcon,
  'dog': DogIcon,
  'paw-print': PawPrintIcon,
  'heart': HeartIcon,
  'smartphone': SmartphoneIcon,
  'dollar-sign': DollarSignIcon,
  'info': InfoIcon,
}

/**
 * Resolve an icon name string (from server DisplayChip.icon) to a Lucide component.
 * Falls back to InfoIcon for unknown names.
 */
export function resolveIconByName(name: string): IconComponent {
  return ICON_NAME_MAP[name] ?? InfoIcon
}
