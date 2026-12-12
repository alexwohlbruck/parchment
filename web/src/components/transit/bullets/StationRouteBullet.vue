<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import RouteBullet from './RouteBullet.vue'
import { bulletFor } from '@/services/transit/portolan/portolan-bullets.service'
import { getRouteBulletLabel } from '@/lib/transit/route-type'
import type { TransitDeparture } from '@/types/place.types'

const props = defineProps<{
  route: Omit<TransitDeparture['route'], 'agencyId'>
  /** Where the route is seen from: portolan resolves its curated bullet against this point. */
  lat?: number
  lng?: number
  size?: 'sm' | 'md' | 'lg'
  title?: string
}>()

const { t } = useI18n()

const curated = computed(() =>
  bulletFor(props.route.id, props.lat, props.lng, props.route.type, [props.route.shortName, props.route.longName]),
)
</script>

<template>
  <RouteBullet
    :label="curated?.label || getRouteBulletLabel(route, t)"
    :color="curated?.color || route.color"
    :shape="curated?.shape"
    :text-color="curated?.color ? null : route.textColor"
    :size="size"
    :title="title"
  />
</template>
