<script setup lang="ts">
import { capitalize } from '@/lib/string'
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { ItemIcon } from '@/components/ui/item-icon'
import { ItemRow } from '@/components/ui/item-row'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import {
  MoreHorizontalIcon,
  PencilIcon,
  Share2Icon,
  Trash2Icon,
  LockIcon,
  ArchiveIcon,
  ArchiveRestoreIcon,
} from 'lucide-vue-next'
import { useI18n } from 'vue-i18n'
import { AppRoute } from '@/router/app-route'
import { useUnits } from '@/composables/useUnits'
import { useRoutesService } from '@/services/library/routes.service'
import { type ThemeColor } from '@/lib/color/theme-color'
import type { Route, RouteMode } from '@/types/routes.types'

const props = defineProps<{ route: Route }>()

const router = useRouter()
const { t } = useI18n()
const { formatDistance } = useUnits()
const routesService = useRoutesService()

// Mode → lucide glyph + theme color, matching the travel-mode palette.
const MODE_ICON: Record<RouteMode, string> = {
  walking: 'Footprints',
  cycling: 'Bike',
  driving: 'CarFront',
}
const MODE_COLOR: Record<RouteMode, ThemeColor> = {
  walking: 'cobalt',
  cycling: 'forest',
  driving: 'violet',
}

const displayName = computed(() =>
  routesService.getRouteDisplayName(props.route),
)
const isPrivate = computed(() => props.route.scheme === 'user-e2ee')

const meta = computed(() => {
  const parts: string[] = [
    capitalize(props.route.mode),
  ]
  const d = props.route.distance ?? props.route.body?.stats?.distance
  if (typeof d === 'number') parts.push(formatDistance(d))
  if (props.route.description) parts.push(props.route.description)
  return parts.join(' · ')
})

function open() {
  router.push({ name: AppRoute.ROUTE_DETAIL, params: { id: props.route.id } })
}
function edit() {
  router.push({
    name: AppRoute.ROUTE_BUILDER_EDIT,
    params: { id: props.route.id },
  })
}
async function share() {
  const url = await routesService.createShareLink(props.route.id)
  if (url) await navigator.clipboard.writeText(url).catch(() => {})
}
async function remove() {
  await routesService.confirmAndDeleteRoute(props.route.id)
}
</script>

<template>
  <ItemRow
    :title="displayName"
    size="md"
    interactive
    has-details
    @click="open"
  >
    <template #icon="{ size }">
      <ItemIcon :icon="MODE_ICON[route.mode]" :color="MODE_COLOR[route.mode]" :size="size" />
    </template>

    <template #title-trailing>
      <LockIcon v-if="isPrivate" class="size-3 text-muted-foreground shrink-0" />
    </template>

    <template #details="{ detailClass }">
      <div class="text-muted-foreground truncate" :class="detailClass">{{ meta }}</div>
    </template>

    <template #trailing>
      <DropdownMenu>
        <DropdownMenuTrigger as-child @click.stop>
          <Button variant="ghost" size="icon" :aria-label="t('general.more')" class="shrink-0">
            <MoreHorizontalIcon class="size-4" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" @click.stop>
          <DropdownMenuItem @click="edit">
            <PencilIcon class="size-4" /> {{ t('general.edit') }}
          </DropdownMenuItem>
          <DropdownMenuItem v-if="!isPrivate" @click="share">
            <Share2Icon class="size-4" /> {{ t('library.routeDetail.copyShareLink') }}
          </DropdownMenuItem>
          <DropdownMenuItem
            @click="routesService.setArchived(route.id, !route.archivedAt)"
          >
            <component
              :is="route.archivedAt ? ArchiveRestoreIcon : ArchiveIcon"
              class="size-4"
            />
            {{ t(route.archivedAt ? 'general.unarchive' : 'general.archive') }}
          </DropdownMenuItem>
          <DropdownMenuSeparator />
          <DropdownMenuItem class="text-destructive" @click="remove">
            <Trash2Icon class="size-4" /> {{ t('general.delete') }}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
    </template>
  </ItemRow>
</template>
