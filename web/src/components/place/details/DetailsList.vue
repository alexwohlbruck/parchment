<script setup lang="ts">
import {
  PhoneIcon,
  GlobeIcon,
  MapPinIcon,
  UtensilsCrossedIcon,
  WifiIcon,
  TreesIcon,
  AccessibilityIcon,
  CigaretteIcon,
  ToiletIcon,
  MailIcon,
  LinkIcon,
  PlusIcon,
  Grid3x3Icon,
  ClockIcon,
} from 'lucide-vue-next'
import DetailItem from './DetailItem.vue'
import type { Place, DisplayChip, OpeningHours } from '@/types/place.types'
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  getWifiStatus,
  parseCuisines,
  placeWebsites,
} from '@/lib/place/place-details'
import {
  describeOpeningStatus,
  formatRawHours,
  getLocalDayAndTime,
  getTimezoneDifference,
  openingStatusLine,
  resolveOpeningStatus,
  type OpeningStatus,
} from '@/lib/place/place-hours'
import { resolveIconByName } from '@/components/place/display-chip-icons'
import { SOURCE } from '@/lib/place/sources'
import { encode } from 'pluscodes'
import { loadWhatFreeWords } from '@server/lib/whatfreewords'
import PlaceSection from './PlaceSection.vue'
import DetailActions from './DetailActions.vue'
import DetailDisclosure from './DetailDisclosure.vue'
import CopyButton from '@/components/ui/copy-button/CopyButton.vue'
import { formatClockTime } from '@/lib/time-format'
import { getOsmTagLabel } from '@/lib/place/osm-tag-labels'
import {
  getAddressDisplay,
  getAddressSecondary,
  getFullAddress,
} from '@/lib/place/address-lines'

const props = defineProps<{
  place: Partial<Place>
}>()

const { t, locale } = useI18n()

const cuisines = computed(() => {
  if (!props.place) return null
  const amenity = props.place.amenities?.cuisine?.value as string
  return amenity ? parseCuisines(amenity) : null
})

/** Diet chips from server-computed displayChips (section === 'diet') */
const dietChips = computed((): DisplayChip[] =>
  (props.place?.displayChips ?? []).filter(c => c.section === 'diet')
)

const hasCuisineSection = computed(() =>
  (cuisines.value && cuisines.value.length > 0) || dietChips.value.length > 0
)

const osmUrl = computed(() => {
  if (!props.place) return ''
  const osmSource = props.place.sources?.find(s => s.id === SOURCE.OSM)
  return osmSource?.url || ''
})

const coordinates = computed(() => {
  if (!props.place?.geometry) return null
  return props.place.geometry.value.center
})

const phoneValue = computed(() => props.place?.contactInfo?.phone?.value)
const emailValue = computed(() => props.place?.contactInfo?.email?.value)

const websiteUrls = computed(() => placeWebsites(props.place))

/** Keep a single value accessor for old callers */
const websiteValue = computed(() => websiteUrls.value[0] ?? null)

const wifiStatus = computed(() => {
  if (!props.place) return null
  const wifiAmenity = props.place.amenities?.['internet_access']
    ?.value as string
  if (!wifiAmenity) return null

  const wifiTags = {
    internet_access: wifiAmenity,
    'internet_access:ssid': props.place.amenities?.['internet_access:ssid']
      ?.value as string,
    'internet_access:fee': props.place.amenities?.['internet_access:fee']
      ?.value as string,
    'internet_access:password': props.place.amenities?.[
      'internet_access:password'
    ]?.value as string,
  }

  return getWifiStatus(wifiTags)
})

const wifiSubfields = computed(() => {
  if (!wifiStatus.value) return []

  return [
    {
      key: 'ssid',
      label: t(
        'place.osmTags.labels.internet_access_ssid',
        getOsmTagLabel('internet_access:ssid'),
      ),
      value: wifiStatus.value.ssid,
    },
    {
      key: 'password',
      label: t(
        'place.osmTags.labels.internet_access_password',
        getOsmTagLabel('internet_access:password'),
      ),
      value: wifiStatus.value.password,
    },
  ].filter(
    (field): field is { key: string; label: string; value: string } =>
      typeof field.value === 'string' && field.value.length > 0,
  )
})

const outdoorSeating = computed(() => {
  if (!props.place) return false
  const seating = props.place.amenities?.['outdoor_seating']?.value
  return seating === 'yes' || seating === true
})

const wheelchairAccess = computed(
  () => props.place?.amenities?.wheelchair?.value || null,
)
const smokingStatus = computed(
  () => props.place?.amenities?.smoking?.value || null,
)
const restroomAccess = computed(
  () => props.place?.amenities?.toilets?.value || null,
)
const wheelchairRestroomAccess = computed(
  () => props.place?.amenities?.['toilets:wheelchair']?.value || null,
)

function formatCoordinates(lat: number, lng: number) {
  return `${lat.toFixed(6)}, ${lng.toFixed(6)}`
}

const plusCode = computed(() => {
  if (!coordinates.value) return null
  return encode(
    {
      latitude: coordinates.value.lat,
      longitude: coordinates.value.lng,
    },
    10,
  )
})

/** The point's what3words address, worked out on the device once the word data loads. */
const what3words = ref<string | null>(null)
watch(
  coordinates,
  async point => {
    what3words.value = null
    if (!point) return
    try {
      const words = (await loadWhatFreeWords()).latLngToWords(point.lat, point.lng)
      // The place may have changed while the data loaded.
      if (coordinates.value === point) what3words.value = words && `///${words}`
    } catch {
      // Leave the row out; coordinates and the plus code still show.
    }
  },
  { immediate: true },
)

const isAddressExpanded = ref(false)
const isHoursExpanded = ref(false)

// A permanently closed place's leftover weekly schedule describes a business
// that no longer exists, so the status stands alone with nothing to expand.
const canExpandHours = computed(() => {
  const hours = props.place.openingHours?.value
  return !!hours && hours.regularHours.length > 0 && !hours.isPermanentlyClosed
})

const formatTime = (time: string) => formatClockTime(time)

const weekHours = computed(() => {
  const hours = props.place.openingHours?.value
  if (!hours) return []
  const today = getLocalDayAndTime(props.place.timezone).day
  return [0, 1, 2, 3, 4, 5, 6].map(day => {
    const slot = hours.regularHours.find(h => h.day === day)
    return {
      day,
      name: t(`place.hours.days.${day}`),
      isToday: day === today,
      time: slot ? `${formatTime(slot.open)} - ${formatTime(slot.close)}` : null,
    }
  })
})

function formatOpeningHours(hours: OpeningHours) {
  if (!hours || !hours.rawText) return ''

  if (hours.isPermanentlyClosed) return t('place.hours.permanentlyClosed')
  if (hours.isTemporarilyClosed) {
    return hours.nextOpenDate
      ? t('place.hours.temporarilyClosedUntil', { date: new Date(hours.nextOpenDate).toLocaleDateString() })
      : t('place.hours.temporarilyClosed')
  }
  if (hours.isOpen24_7) return t('place.hours.open247')

  return hours.rawText.split(';').join('\n')
}

const OPENING_STATUS_COLORS: Record<OpeningStatus['state'], string> = {
  open: 'text-forest-500',
  open24_7: 'text-forest-500',
  opensLater: 'text-compass-500',
  temporarilyClosed: 'text-compass-500',
  closed: 'text-coral-500',
  permanentlyClosed: 'text-coral-500',
}

const openingStatus = computed(() => {
  const hours = props.place.openingHours?.value
  if (!hours) return { status: '', color: '' }

  const status = resolveOpeningStatus(hours, props.place.timezone)
  if (!status) {
    // Nothing the schedule can be trusted to say — a seasonal rule, or a
    // mapper who wrote prose. Their own words beat both a blank row and a
    // made-up "Closed".
    return { status: formatRawHours(hours), color: '' }
  }

  return {
    status: openingStatusLine(describeOpeningStatus(status, t)),
    color: OPENING_STATUS_COLORS[status.state],
  }
})

// Which clock the hours below are kept on, when it isn't the reader's.
const hoursTimezoneNotice = computed(() =>
  getTimezoneDifference(props.place.timezone, locale.value),
)

</script>

<template>
  <div class="flex flex-col gap-2">
    <!-- Primary Information Card -->
    <PlaceSection v-if="place.address || phoneValue || websiteValue || emailValue || place.openingHours">
      <template #main>
        <div class="space-y-4">
        <!-- Address Section -->
        <div v-if="place.address">
          <DetailDisclosure
            v-if="coordinates || plusCode"
            v-model:open="isAddressExpanded"
            :icon="MapPinIcon"
            :title="getAddressDisplay(place.address.value)"
            :subtitle="getAddressSecondary(place.address.value)"
            align="start"
          >
            <template #actions>
              <DetailActions
                :copy-value="place.address.value.formatted || getFullAddress(place.address.value)"
                :copy-message="t('place.details.addressCopied')"
                :osm-url="osmUrl"
                :coordinates="coordinates"
              />
            </template>
            <div class="space-y-3">
              <DetailItem
                v-if="coordinates"
                :icon="GlobeIcon"
                :value="formatCoordinates(coordinates.lat, coordinates.lng)"
                :copyValue="formatCoordinates(coordinates.lat, coordinates.lng)"
                :osmUrl="osmUrl"
                :coordinates="coordinates"
                :label="t('place.details.coordinates')"
              />
              <DetailItem
                v-if="plusCode"
                :icon="PlusIcon"
                :value="plusCode"
                :copyValue="plusCode"
                :osmUrl="osmUrl"
                :coordinates="coordinates"
                :label="t('place.details.plusCode')"
              />
              <DetailItem
                v-if="what3words"
                :icon="Grid3x3Icon"
                :value="what3words"
                :copyValue="what3words"
                :osmUrl="osmUrl"
                :coordinates="coordinates"
                :label="t('place.details.what3words')"
              />
            </div>
          </DetailDisclosure>

          <DetailItem
            v-else
            :icon="MapPinIcon"
            :value="getAddressDisplay(place.address.value)"
            :description="getAddressSecondary(place.address.value)"
            :copyValue="place.address.value.formatted || getFullAddress(place.address.value)"
            :osmUrl="osmUrl"
            :coordinates="coordinates"
            :label="t('place.details.address')"
          />
        </div>

        <!-- Hours -->
        <div v-if="place.openingHours">
          <DetailDisclosure
            v-if="canExpandHours"
            v-model:open="isHoursExpanded"
            :icon="ClockIcon"
            :subtitle="t('place.hours.seeHours')"
          >
            <template #title>
              <span :class="openingStatus.color">{{ openingStatus.status }}</span>
            </template>
            <template #actions>
              <DetailActions
                :copy-value="formatOpeningHours(place.openingHours.value)"
                :copy-message="t('place.details.hoursCopied')"
                :osm-url="osmUrl"
              />
            </template>
            <div class="text-sm text-muted-foreground space-y-1">
              <div
                v-for="row in weekHours"
                :key="row.day"
                class="flex justify-between"
                :class="{ 'font-medium text-foreground': row.isToday }"
              >
                <span>{{ row.name }}</span>
                <span>{{ row.time ?? t('place.hours.closed') }}</span>
              </div>
              <div v-if="hoursTimezoneNotice" class="mt-2 text-xs text-muted-foreground">
                {{ t('place.hours.localTimeNotice', {
                  time: hoursTimezoneNotice.localTime,
                  zone: hoursTimezoneNotice.label,
                }) }}
              </div>
            </div>
          </DetailDisclosure>

          <DetailItem
            v-else-if="openingStatus.status"
            :icon="ClockIcon"
            :osmUrl="osmUrl"
            :copyValue="formatOpeningHours(place.openingHours.value)"
          >
            <div class="flex flex-col">
              <span :class="openingStatus.color">{{ openingStatus.status }}</span>
            </div>
          </DetailItem>
        </div>

          <!-- Phone -->
          <DetailItem
            v-if="phoneValue"
            :icon="PhoneIcon"
            :value="phoneValue"
            :copyValue="phoneValue"
            :osmUrl="osmUrl"
            :href="`tel:${phoneValue}`"
            :label="t('place.details.phoneNumber')"
          />

          <!-- Websites -->
          <DetailItem
            v-for="url in websiteUrls"
            :key="url"
            :icon="LinkIcon"
            :value="url"
            :osmUrl="osmUrl"
            :copyValue="url"
            :href="url"
            target="_blank"
            :label="t('place.details.website')"
          />

          <!-- Email -->
          <DetailItem
            v-if="emailValue"
            :icon="MailIcon"
            :value="emailValue"
            :copyValue="emailValue"
            :osmUrl="osmUrl"
            :href="`mailto:${emailValue}`"
            :label="t('place.details.emailAddress')"
          />
        </div>
      </template>
    </PlaceSection>

    <!-- Food & Cuisine Card -->
    <PlaceSection v-if="hasCuisineSection">
      <template #main>
        <div class="space-y-2">
          <!-- Cuisine chips -->
          <div v-if="cuisines && cuisines.length > 0" class="flex gap-3 items-center">
            <UtensilsCrossedIcon class="size-4 text-muted-foreground shrink-0" />
            <div class="flex flex-wrap gap-1">
              <span
                v-for="cuisine in cuisines"
                :key="cuisine"
                class="inline-flex items-center rounded-full bg-primary/10 px-2.5 py-0.5 text-xs font-semibold text-primary transition-colors"
              >
                {{ cuisine }}
              </span>
            </div>
          </div>

          <!-- Diet chips (server-computed) -->
          <div v-if="dietChips.length > 0" class="flex flex-wrap gap-1.5" :class="{ 'ml-7': cuisines && cuisines.length > 0 }">
            <span
              v-for="chip in dietChips"
              :key="`${chip.key}_${chip.value}`"
              class="inline-flex items-center gap-1 rounded-full border bg-muted px-2 py-0.5 text-xs text-foreground"
            >
              <component :is="resolveIconByName(chip.icon)" class="size-3" />
              <span>{{ chip.label }}</span>
            </span>
          </div>
        </div>
      </template>
    </PlaceSection>

    <!-- Amenities Card -->
    <PlaceSection v-if="wifiStatus || outdoorSeating || wheelchairAccess || smokingStatus || restroomAccess || wheelchairRestroomAccess">
      <template #main>
        <!-- WiFi -->
        <div
          v-if="wifiStatus"
          class="flex gap-3 group min-w-0"
        >
          <WifiIcon class="mt-0.5 size-4 shrink-0 text-muted-foreground" />
          <div class="flex min-w-0 flex-1 flex-col">
            <div class="min-w-0">
              <div class="text-sm leading-tight text-muted-foreground">
                {{ t('place.osmTags.labels.internet_access') }}
              </div>
              <div class="leading-snug break-words">
                {{ wifiStatus.label }}
              </div>
            </div>

            <div
              v-if="wifiSubfields.length > 0"
              class="mt-1 divide-y divide-border/50"
            >
              <div
                v-for="field in wifiSubfields"
                :key="field.key"
                class="flex min-h-8 min-w-0 items-center gap-2 py-1"
              >
                <div class="w-24 shrink-0 truncate text-xs text-muted-foreground">
                  {{ field.label }}
                </div>
                <div class="min-w-0 flex-1 break-all text-sm leading-snug text-foreground">
                  {{ field.value }}
                </div>
                <CopyButton
                  :text="field.value"
                  :message="t('place.osmTags.copiedMessage', { label: field.label })"
                  class="-mr-1 shrink-0 opacity-60 transition-opacity hover:opacity-100"
                />
              </div>
            </div>
          </div>
          <DetailActions :osm-url="osmUrl" :coordinates="coordinates" />
        </div>

        <!-- Outdoor Seating -->
        <DetailItem
          v-if="outdoorSeating"
          :icon="TreesIcon"
          :value="t('place.details.outdoorSeating')"
        />

        <!-- Wheelchair Access -->
        <DetailItem
          v-if="wheelchairAccess"
          :icon="AccessibilityIcon"
          :value="wheelchairAccess === 'yes'
            ? t('place.details.wheelchairAccessible')
            : t('place.details.notWheelchairAccessible')"
        />

        <!-- Smoking -->
        <DetailItem
          v-if="smokingStatus"
          :icon="CigaretteIcon"
          :value="smokingStatus === 'no'
            ? t('place.details.noSmoking')
            : smokingStatus === 'outside'
            ? t('place.details.smokingOutside')
            : t('place.details.smokingAllowed')"
        />

        <!-- Restroom Access -->
        <DetailItem
          v-if="restroomAccess || wheelchairRestroomAccess"
          :icon="ToiletIcon"
          :value="wheelchairRestroomAccess === 'yes'
            ? t('place.details.wheelchairRestroom')
            : restroomAccess === 'yes'
            ? t('place.details.hasRestroom')
            : t('place.details.noRestroom')"
        />
      </template>
    </PlaceSection>
  </div>
</template>
