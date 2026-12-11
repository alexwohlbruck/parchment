<script setup lang="ts">
import OnboardingHeader from './OnboardingHeader.vue'
import { computed, inject, onMounted, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeToRefs } from 'pinia'
import { useThemeStore } from '@/stores/theme.store'
import { ACCENT_COLORS } from '@/lib/theme/themes'
import { useAppStore } from '@/stores/app.store'
import { useAuthStore } from '@/stores/auth.store'
import { useCommandStore } from '@/stores/command/command.store'
import { CommandName } from '@/lib/command/command-name'
import { palette } from '@/lib/color/palette'
import type { PaletteColor } from '@/lib/color/palette'
import { UnitSystem } from '@/types/map.types'
import type { Locale } from '@/lib/i18n'
import { updatePreferences } from '@/services/preferences.service'
import { Sun, Moon, Monitor, Check, Palette } from 'lucide-vue-next'
import {
  Select,
  SelectContent,
  SelectGroup,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select'
import { validateKey } from './context'

const { t, locale } = useI18n()
const themeStore = useThemeStore()
const appStore = useAppStore()
const authStore = useAuthStore()
const commandStore = useCommandStore()
const { accentColor, colorScheme } = storeToRefs(themeStore)
const { setAccentColor, setColorScheme } = themeStore
const { unitSystem } = storeToRefs(appStore)

const languageOptions = computed(() =>
  commandStore.getCommandArgumentOptions(
    CommandName.UPDATE_LANGUAGE,
    'language',
  ),
)

const modeOptions = computed(() => [
  {
    value: 'auto' as const,
    icon: Monitor,
    label: t('onboarding.theme.modes.auto'),
  },
  {
    value: 'light' as const,
    icon: Sun,
    label: t('onboarding.theme.modes.light'),
  },
  {
    value: 'dark' as const,
    icon: Moon,
    label: t('onboarding.theme.modes.dark'),
  },
])

// Persist language and unit preferences to backend
watch([locale, unitSystem], ([newLocale, newUnitSystem]) => {
  if (!authStore.me) return
  updatePreferences({
    language: newLocale as Locale,
    unitSystem: newUnitSystem as UnitSystem,
  }).catch(() => {})
})

const validation = inject(validateKey)

onMounted(() => {
  validation?.register(() => true)
})
</script>

<template>
  <div class="flex flex-col gap-6">
    <OnboardingHeader
      :title="t('onboarding.theme.title')"
      :description="t('onboarding.theme.description')"
      :icon="Palette"
    />

    <!-- Language & Units -->
    <div class="grid grid-cols-1 gap-4 rounded-2xl border bg-muted/20 p-4 min-[360px]:grid-cols-2">
      <div class="flex flex-col gap-2">
        <label for="onboarding-language" class="text-sm font-medium">
          {{ t('onboarding.theme.languageLabel') }}
        </label>
        <Select v-model="locale">
          <SelectTrigger id="onboarding-language" class="w-full bg-background">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem
              v-for="lang in languageOptions"
              :key="lang.value.toString()"
              :value="lang.value.toString()"
            >
              {{ lang.name }}
            </SelectItem>
          </SelectContent>
        </Select>
      </div>

      <div class="flex flex-col gap-2">
        <label for="onboarding-units" class="text-sm font-medium">
          {{ t('onboarding.theme.unitsLabel') }}
        </label>
        <Select v-model="unitSystem">
          <SelectTrigger id="onboarding-units" class="w-full bg-background">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectGroup>
              <SelectItem :value="UnitSystem.METRIC">
                {{ t('onboarding.theme.metric') }}
              </SelectItem>
              <SelectItem :value="UnitSystem.IMPERIAL">
                {{ t('onboarding.theme.imperial') }}
              </SelectItem>
            </SelectGroup>
          </SelectContent>
        </Select>
      </div>
    </div>

    <!-- Accent color -->
    <div>
      <p class="text-sm font-medium mb-3">
        {{ t('onboarding.theme.colorLabel') }}
      </p>
      <div class="flex flex-wrap gap-3 rounded-2xl border bg-muted/20 p-4">
        <button
          v-for="color in ACCENT_COLORS"
          :key="color"
          class="size-8 rounded-full transition-all duration-150 flex items-center justify-center cursor-pointer"
          :class="[
            accentColor === color
              ? 'ring-2 ring-offset-2 ring-offset-background ring-primary scale-110'
              : 'hover:scale-110',
          ]"
          :style="{ backgroundColor: palette[color as PaletteColor]?.[500] }"
          :aria-label="t(`settings.appearance.appTheme.color.values.${color}`)"
          :aria-pressed="accentColor === color"
          @click="setAccentColor(color)"
        >
          <Check
            v-if="accentColor === color"
            class="size-3.5 text-white drop-shadow-sm"
          />
        </button>
      </div>
    </div>

    <!-- Display mode -->
    <div>
      <p class="text-sm font-medium mb-3">
        {{ t('onboarding.theme.modeLabel') }}
      </p>
      <div class="grid grid-cols-3 gap-2">
        <button
          v-for="option in modeOptions"
          :key="option.value"
          class="flex flex-col items-center gap-3 rounded-xl border px-2 py-4 transition-colors cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          :aria-pressed="colorScheme === option.value"
          :class="[
            colorScheme === option.value
              ? 'border-primary bg-primary/5'
              : 'hover:border-primary/40',
          ]"
          @click="setColorScheme(option.value)"
        >
          <component :is="option.icon" class="size-5" />
          <span class="text-sm font-medium">{{ option.label }}</span>
        </button>
      </div>
    </div>
  </div>
</template>
