<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { Fingerprint, Mail } from 'lucide-vue-next'
import { assertPasskey, type StepUpChallenge, type StepUpProof } from '@/services/auth/step-up.service'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { PinInput, PinInputGroup, PinInputInput, PinInputSeparator } from '@/components/ui/pin-input'
import { DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog'

const props = defineProps<{
  begin: (method?: 'email') => Promise<StepUpChallenge>
  /** Resolves to an error message, or null when the proof was accepted. */
  submit: (proof: StepUpProof) => Promise<string | null>
  title: string
  passkeyDescription: string
  emailDescription: string
  usePasskeyLabel: string
  emailInsteadLabel: string
  actionLabel: string
  failedMessage: string
}>()

const stepUp = shallowRef<StepUpChallenge | null>(null)
const code = ref<string[]>([])
const busy = ref(false)
const error = ref<string | null>(null)

const codeComplete = computed(() => /^\d{8}$/.test(code.value.join('')))

async function start(method?: 'email') {
  busy.value = true
  try {
    stepUp.value = await props.begin(method)
    code.value = []
  } catch {
    error.value = props.failedMessage
  } finally {
    busy.value = false
  }
}

async function finish(proof: StepUpProof) {
  error.value = await props.submit(proof)
  if (error.value && stepUp.value?.method === 'passkey') void start()
}

async function usePasskey() {
  if (stepUp.value?.method !== 'passkey') return
  busy.value = true
  error.value = null
  try {
    await finish({ passkey: await assertPasskey(stepUp.value.options) })
  } catch {
    error.value = props.failedMessage
    void start()
  } finally {
    busy.value = false
  }
}

async function submitCode() {
  if (!codeComplete.value) return
  busy.value = true
  error.value = null
  try {
    await finish({ code: code.value.join('') })
  } finally {
    busy.value = false
  }
}

onMounted(() => start())
</script>

<template>
  <div class="flex flex-col gap-5">
    <DialogHeader class="items-center sm:text-center">
      <div class="flex size-11 items-center justify-center rounded-full bg-muted">
        <Mail v-if="stepUp?.method === 'email'" class="size-5 text-muted-foreground" />
        <Fingerprint v-else class="size-5 text-muted-foreground" />
      </div>
      <DialogTitle>{{ title }}</DialogTitle>
      <DialogDescription>
        {{ stepUp?.method === 'email' ? emailDescription : passkeyDescription }}
      </DialogDescription>
    </DialogHeader>

    <div v-if="!stepUp" class="flex justify-center py-2">
      <Spinner class="size-5" />
    </div>

    <template v-else-if="stepUp.method === 'passkey'">
      <Button variant="destructive" class="w-full" :disabled="busy" @click="usePasskey">
        <Spinner v-if="busy" class="size-4 mr-2" />
        {{ usePasskeyLabel }}
      </Button>
      <button
        type="button"
        class="text-sm text-muted-foreground hover:text-foreground"
        :disabled="busy"
        @click="start('email')"
      >
        {{ emailInsteadLabel }}
      </button>
    </template>

    <form v-else class="flex flex-col gap-5" @submit.prevent="submitCode">
      <PinInput
        v-model="code"
        otp
        mode="eager"
        placeholder="○"
        class="flex justify-center"
        @complete="submitCode"
      >
        <PinInputGroup>
          <template v-for="(id, index) in 8" :key="id">
            <PinInputInput
              :index="index"
              inputmode="numeric"
              pattern="[0-9]*"
              class="h-10 w-9 text-sm font-semibold"
            />
            <PinInputSeparator v-if="index === 3" class="text-muted-foreground" />
          </template>
        </PinInputGroup>
      </PinInput>
      <Button type="submit" variant="destructive" class="w-full" :disabled="busy || !codeComplete">
        <Spinner v-if="busy" class="size-4 mr-2" />
        {{ actionLabel }}
      </Button>
    </form>

    <p v-if="error" class="text-sm text-destructive text-center">{{ error }}</p>
  </div>
</template>
