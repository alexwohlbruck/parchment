<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { siApple, siGooglemaps } from 'simple-icons'
import { UploadIcon } from 'lucide-vue-next'
import { SettingsSection } from '@/components/settings'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { H6 } from '@/components/ui/typography'
import Caption from '@/components/ui/typography/Caption.vue'
import BrandIcon from '@/components/ui/brand-icon/BrandIcon.vue'
import PrivacyPicker from '@/components/library/privacy/PrivacyPicker.vue'
import ImportNotesPicker from './ImportNotesPicker.vue'
import { useLibraryImport } from '@/composables/library/useLibraryImport'
import { useCollectionPrivacy } from '@/composables/library/useCollectionPrivacy'

const TAKEOUT_URL = 'https://takeout.google.com/settings/takeout/custom/local_actions,save'

const {
  step,
  failure,
  progress,
  lists,
  labeled,
  counts,
  selectedLists,
  scheme,
  result,
  unmapped,
  noteOutcomes,
  notingPlaces,
  listName,
  importGoogleTakeout,
  importAppleGuide,
  save,
  leaveNotes,
  reset,
} = useLibraryImport()
const { hasIdentity } = useCollectionPrivacy()
const { t } = useI18n()

const fileInput = ref<HTMLInputElement | null>(null)
const guideLink = ref('')

const guessedCount = computed(() =>
  lists.value
    .filter(list => selectedLists.value.includes(list.key))
    .reduce((sum, list) => sum + counts.value[list.key].guessed, 0),
)

const headline = computed(() => {
  const totals = result.value
  if (!totals) return ''
  const imported = totals.places + totals.frequents
  if (imported) return t('libraryImport.done.places', { count: imported }, imported)
  return t(totals.alreadySaved ? 'libraryImport.done.nothingNew' : 'libraryImport.done.none')
})

const doneDetails = computed(() => {
  const totals = result.value
  if (!totals) return ''
  const parts: [string, number][] = [
    ['lists', totals.lists],
    ['frequents', totals.frequents],
    ['alreadySaved', totals.alreadySaved],
    ['notFound', totals.notFound],
  ]
  return parts
    .filter(([, count]) => count > 0)
    .map(([key, count]) => t(`libraryImport.done.${key}`, { count }, count))
    .join(' · ')
})

function onFiles(event: Event) {
  const input = event.target as HTMLInputElement
  const files = Array.from(input.files ?? [])
  input.value = ''
  if (files.length) importGoogleTakeout(files)
}

function toggleList(key: string, checked: boolean) {
  selectedLists.value = checked
    ? [...selectedLists.value, key]
    : selectedLists.value.filter(selected => selected !== key)
}
</script>

<template>
  <SettingsSection
    id="import"
    :title="$t('libraryImport.title')"
    :description="$t('libraryImport.description')"
  >
    <template v-if="step === 'pick'">
      <div class="flex flex-col gap-5">
        <div class="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div class="flex items-start gap-3 min-w-0">
            <BrandIcon :icon="siGooglemaps" :size="20" class="mt-0.5 shrink-0" />
            <div class="min-w-0">
              <H6>{{ $t('libraryImport.google.title') }}</H6>
              <Caption>
                <i18n-t keypath="libraryImport.google.steps" scope="global">
                  <template #takeout>
                    <a :href="TAKEOUT_URL" target="_blank" rel="noopener" class="underline underline-offset-2">
                      {{ $t('libraryImport.google.takeout') }}
                    </a>
                  </template>
                </i18n-t>
              </Caption>
            </div>
          </div>
          <Button variant="outline" :icon="UploadIcon" class="shrink-0" @click="fileInput?.click()">
            {{ $t('libraryImport.google.choose') }}
          </Button>
          <input
            ref="fileInput"
            type="file"
            class="hidden"
            accept=".zip,.csv,.json"
            multiple
            @change="onFiles"
          />
        </div>

        <div class="flex flex-col gap-3">
          <div class="flex items-start gap-3">
            <BrandIcon :icon="siApple" :size="20" use-theme-color class="mt-0.5 shrink-0" />
            <div class="min-w-0">
              <H6>{{ $t('libraryImport.apple.title') }}</H6>
              <Caption>{{ $t('libraryImport.apple.steps') }}</Caption>
            </div>
          </div>
          <form class="flex gap-2" @submit.prevent="guideLink.trim() && importAppleGuide(guideLink)">
            <Input
              v-model="guideLink"
              type="url"
              inputmode="url"
              :placeholder="$t('libraryImport.apple.placeholder')"
            />
            <Button type="submit" variant="outline" :disabled="!guideLink.trim()">
              {{ $t('libraryImport.apple.import') }}
            </Button>
          </form>
        </div>

        <Caption v-if="failure" class="text-destructive">
          {{ $t(`libraryImport.failures.${failure}`) }}
        </Caption>
      </div>
    </template>

    <div v-else-if="step === 'reading' || step === 'saving'" class="flex items-center gap-3 py-2">
      <Spinner class="size-4" />
      <Caption>
        <template v-if="progress.total">
          {{ $t(step === 'reading' ? 'libraryImport.finding' : 'libraryImport.saving', progress) }}
        </template>
        <template v-else>{{ $t('libraryImport.reading') }}</template>
      </Caption>
    </div>

    <template v-else-if="step === 'review'">
      <div class="flex flex-col gap-4">
        <label
          v-for="list in lists"
          :key="list.key"
          class="flex items-start gap-3 cursor-pointer"
        >
          <Checkbox
            class="mt-0.5"
            :model-value="selectedLists.includes(list.key)"
            @update:model-value="toggleList(list.key, $event === true)"
          />
          <div class="flex flex-col min-w-0">
            <H6 class="truncate">{{ listName(list) }}</H6>
            <Caption>
              {{ $t('libraryImport.review.places', { count: counts[list.key].total - counts[list.key].missing }, counts[list.key].total - counts[list.key].missing) }}
              <template v-if="counts[list.key].missing">
                · {{ $t('libraryImport.review.missing', { count: counts[list.key].missing }, counts[list.key].missing) }}
              </template>
            </Caption>
          </div>
        </label>

        <Caption v-if="labeled.length">
          {{ $t('libraryImport.review.frequents', { names: labeled.map(entry => entry.name).join(', ') }) }}
        </Caption>
        <Caption v-if="guessedCount">
          {{ $t('libraryImport.review.guessed', { count: guessedCount }, guessedCount) }}
        </Caption>

        <PrivacyPicker v-model="scheme" :has-identity="hasIdentity" />

        <div class="flex gap-2">
          <Button :disabled="!selectedLists.length && !labeled.length" @click="save">
            {{ $t('libraryImport.review.save') }}
          </Button>
          <Button variant="ghost" @click="reset">{{ $t('libraryImport.review.cancel') }}</Button>
        </div>
      </div>
    </template>

    <template v-else-if="step === 'done' && result">
      <div class="flex flex-col gap-5">
        <div class="flex flex-col gap-1">
          <H6>
            {{ headline }}
          </H6>
          <Caption v-if="doneDetails">{{ doneDetails }}</Caption>
          <Caption v-if="failure" class="text-destructive">
            {{ $t(`libraryImport.failures.${failure}`) }}
          </Caption>
        </div>

        <ImportNotesPicker
          v-if="unmapped.length"
          :places="unmapped"
          :outcomes="noteOutcomes"
          :busy="notingPlaces"
          @submit="leaveNotes"
        />

        <div>
          <Button variant="outline" @click="reset">{{ $t('libraryImport.done.again') }}</Button>
        </div>
      </div>
    </template>
  </SettingsSection>
</template>
