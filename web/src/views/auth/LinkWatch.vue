<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { CircleCheckIcon, WatchIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { PinInput, PinInputGroup, PinInputInput, PinInputSeparator } from '@/components/ui/pin-input'
import { toast } from '@/lib/toast'
import { WATCH_NAME_KEYS } from '@/lib/auth/session-device'
import {
  approveDeviceCode,
  denyDeviceCode,
  describeDeviceCode,
} from '@/services/auth/device-code.service'
import type { DeviceCodeRequest } from '@/types/session.types'

const CODE_LENGTH = 6

const route = useRoute()
const { t } = useI18n()

const digits = ref<string[]>([])
const request = shallowRef<DeviceCodeRequest | null>(null)
const error = ref<'invalid' | 'tooMany' | null>(null)
const busy = ref(false)
const done = ref(false)

const code = computed(() => digits.value.join('').toUpperCase())
const deviceName = computed(() => request.value && t(WATCH_NAME_KEYS[request.value.platform]))

async function lookUp() {
  if (code.value.length !== CODE_LENGTH || busy.value) return
  busy.value = true
  error.value = null
  try {
    request.value = await describeDeviceCode(code.value)
  } catch (cause) {
    error.value = (cause as { response?: { status?: number } }).response?.status === 429 ? 'tooMany' : 'invalid'
  } finally {
    busy.value = false
  }
}

async function decide(approve: boolean) {
  busy.value = true
  try {
    await (approve ? approveDeviceCode(code.value) : denyDeviceCode(code.value))
    if (approve) done.value = true
    else reset()
  } catch (error) {
    toast.error(t('watch.link.failed'), { cause: error })
    reset()
  } finally {
    busy.value = false
  }
}

function reset() {
  request.value = null
  digits.value = []
}

onMounted(() => {
  const prefilled = route.query.code
  if (typeof prefilled !== 'string') return
  digits.value = [...prefilled.replace(/[\s-]/g, '').slice(0, CODE_LENGTH)]
  lookUp()
})
</script>

<template>
  <div class="flex h-full items-center justify-center overflow-y-auto bg-background p-6">
    <div class="w-full max-w-sm space-y-6">
      <div class="flex justify-center">
        <img src="@/assets/parchment.svg" alt="Parchment" class="size-12 dark:invert" />
      </div>

      <div v-if="done" class="space-y-3 text-center" data-testid="link-done">
        <CircleCheckIcon class="mx-auto size-8 text-success" />
        <h1 class="text-xl font-semibold">{{ t('watch.link.done') }}</h1>
      </div>

      <template v-else-if="request">
        <div class="space-y-1 text-center">
          <WatchIcon class="mx-auto mb-2 size-6 text-muted-foreground" />
          <h1 class="text-xl font-semibold" data-testid="link-confirm">
            {{ t('watch.link.confirm', { device: deviceName }) }}
          </h1>
          <p class="text-sm text-muted-foreground">{{ request.model }}</p>
        </div>
        <div class="flex gap-2">
          <Button variant="ghost" class="flex-1" :disabled="busy" @click="decide(false)">
            {{ t('general.cancel') }}
          </Button>
          <Button class="flex-1" :disabled="busy" @click="decide(true)">
            <Spinner v-if="busy" class="size-4" />
            {{ t('watch.link.signIn') }}
          </Button>
        </div>
      </template>

      <form v-else class="space-y-4" @submit.prevent="lookUp">
        <h1 class="text-center text-xl font-semibold">{{ t('watch.link.title') }}</h1>
        <div class="space-y-2">
          <label id="watch-code-label" class="block text-center text-sm text-muted-foreground">
            {{ t('watch.link.codeLabel') }}
          </label>
          <PinInput
            v-model="digits"
            class="justify-center"
            aria-labelledby="watch-code-label"
            :disabled="busy"
            @complete="lookUp"
          >
            <PinInputGroup>
              <PinInputInput v-for="index in 3" :key="index" :index="index - 1" class="uppercase" />
            </PinInputGroup>
            <PinInputSeparator />
            <PinInputGroup>
              <PinInputInput v-for="index in 3" :key="index" :index="index + 2" class="uppercase" />
            </PinInputGroup>
          </PinInput>
          <p v-if="error" class="text-center text-sm text-destructive" role="alert">
            {{ error === 'tooMany' ? t('watch.link.tooMany') : t('watch.link.invalid') }}
          </p>
        </div>
        <Button type="submit" class="w-full" :disabled="code.length !== CODE_LENGTH || busy">
          <Spinner v-if="busy" class="size-4" />
          {{ t('general.continue') }}
        </Button>
      </form>
    </div>
  </div>
</template>
