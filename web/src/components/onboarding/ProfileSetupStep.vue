<script setup lang="ts">
import OnboardingHeader from './OnboardingHeader.vue'
import { ref, inject, onMounted, onBeforeUnmount, computed, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import { storeToRefs } from 'pinia'
import { useForm } from 'vee-validate'
import { toTypedSchema } from '@vee-validate/zod'
import { z } from 'zod'
import { useAuthStore } from '@/stores/auth.store'
import { useUserService } from '@/services/auth/user.service'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { validateKey } from './context'
import {
  FormField,
  FormItem,
  FormLabel,
  FormControl,
  FormMessage,
} from '@/components/ui/form'
import { Input } from '@/components/ui/input'
import { Camera, X } from 'lucide-vue-next'
import AvatarPicker from '@/components/profile/AvatarPicker.vue'
import AliasInput from '@/components/identity/AliasInput.vue'
import { useAliasAvailability } from '@/composables/identity/useAliasAvailability'

const { t } = useI18n()
const authStore = useAuthStore()
const userService = useUserService()
const identityStore = useIdentityStore()
const { domain } = storeToRefs(identityStore)

const schema = toTypedSchema(
  z.object({
    firstName: z.string().min(1, t('onboarding.profile.firstName')),
    lastName: z.string().optional(),
  }),
)

const { validate: validateForm, values } = useForm({
  validationSchema: schema,
  initialValues: {
    firstName: authStore.me?.firstName ?? '',
    lastName: authStore.me?.lastName ?? '',
  },
})

const avatarPreview = ref<string | null>(authStore.me?.picture || null)
const avatarImage = ref<Blob | null>(null)
const uploading = ref(false)

const currentAlias = authStore.me?.alias ?? ''
const aliasInput = ref(currentAlias)
const aliasEdited = ref(!!currentAlias)
const aliasError = ref<string | null>(null)
const {
  valid: isAliasValid,
  available: aliasAvailable,
  status: aliasStatus,
  settled: aliasSettled,
} = useAliasAvailability(aliasInput, currentAlias)

const autoAlias = computed(() =>
  `${values.firstName || ''}${values.lastName || ''}`
    .replace(/\s/g, '')
    .toLowerCase(),
)

watch(
  autoAlias,
  val => {
    if (!aliasEdited.value) aliasInput.value = val
  },
  { immediate: true },
)

watch(aliasInput, () => {
  aliasError.value = null
})

watch(aliasAvailable, available => {
  if (available === false) aliasError.value = t('onboarding.alias.aliasTaken')
})

function onAliasInput(value: string) {
  aliasEdited.value = true
  aliasInput.value = value
}

const COLUMBUS_AVATAR =
  'https://api.dicebear.com/9.x/open-peeps/svg?seed=f&accessories=eyepatch&skinColor=d08b5b&accessoriesProbability=100&face=driven&facialHair=moustache1&facialHairProbability=100&head=hatHip&backgroundColor=b6e3f4'

const placeholderAvatar = computed(() => {
  if (!aliasInput.value) return COLUMBUS_AVATAR
  const seed = aliasInput.value
  return `https://api.dicebear.com/9.x/open-peeps/svg?seed=${encodeURIComponent(seed)}&backgroundColor=b6e3f4,c0aede,d1d4f9,ffd5dc,ffdfbf`
})

const validation = inject(validateKey)

onMounted(() => {
  validation?.register(validateStep)
})

async function validateStep(): Promise<boolean> {
  const { valid } = await validateForm()
  if (!valid) return false

  if (!isAliasValid.value) {
    aliasError.value = t('onboarding.alias.validationError')
    return false
  }

  await aliasSettled()

  if (aliasAvailable.value === false) {
    aliasError.value = t('onboarding.alias.aliasTaken')
    return false
  }

  try {
    uploading.value = true
    aliasError.value = null

    await userService.updateMyProfile({
      firstName: (values.firstName || '').trim(),
      lastName: (values.lastName || '').trim() || null,
      picture: avatarImage.value ? undefined : authStore.me?.picture || placeholderAvatar.value,
    })

    const picture = avatarImage.value
      ? (await userService.uploadAvatar(avatarImage.value)).picture
      : authStore.me?.picture || placeholderAvatar.value

    if (aliasInput.value !== currentAlias) {
      const aliasResult = await identityStore.updateAlias(aliasInput.value)
      if (!aliasResult.success) {
        aliasError.value = aliasResult.error || t('onboarding.alias.saveFailed')
        return false
      }
    }

    authStore.updateUser({
      ...authStore.me!,
      firstName: (values.firstName || '').trim(),
      lastName: (values.lastName || '').trim() || undefined,
      picture,
    })

    return true
  } catch {
    return false
  } finally {
    uploading.value = false
  }
}

function setPreview(url: string | null) {
  if (avatarPreview.value?.startsWith('blob:')) URL.revokeObjectURL(avatarPreview.value)
  avatarPreview.value = url
}

function onCrop(image: Blob) {
  avatarImage.value = image
  setPreview(URL.createObjectURL(image))
}

function removeAvatar() {
  avatarImage.value = null
  setPreview(null)
}

onBeforeUnmount(() => setPreview(null))
</script>

<template>
  <div class="flex flex-col gap-6">
    <OnboardingHeader
      :title="t('onboarding.profile.title')"
      :description="t('onboarding.profile.description')"
    >
      <template #tile>
        <AvatarPicker v-slot="{ choose }" @crop="onCrop">
          <div class="group relative size-20">
            <button
              type="button"
              class="block size-full rounded-[28%] cursor-pointer bg-background p-1 shadow-sm ring-1 ring-border focus-visible:ring-2 focus-visible:ring-ring"
              :aria-label="t('onboarding.profile.chooseAvatar')"
              @click="choose"
            >
              <div
                class="size-full rounded-[24%] overflow-hidden flex items-center justify-center ring-1 ring-border bg-secondary"
              >
                <img
                  :src="avatarPreview || placeholderAvatar"
                  class="size-full object-cover"
                  alt=""
                />
              </div>

              <div
                class="absolute -bottom-1 -right-1 flex size-8 items-center justify-center rounded-full border bg-background shadow-sm transition-colors group-hover:bg-muted"
              >
                <Camera class="size-4 text-muted-foreground" />
              </div>
            </button>

            <button
              v-if="avatarPreview"
              type="button"
              :aria-label="t('onboarding.profile.removeAvatar')"
              class="absolute -top-0.5 -right-0.5 size-6 rounded-full bg-background ring-1 ring-border shadow-sm flex items-center justify-center text-muted-foreground hover:text-destructive opacity-0 group-hover:opacity-100 focus-visible:opacity-100 transition-all duration-200 cursor-pointer z-10"
              @click="removeAvatar"
            >
              <X class="size-3" />
            </button>
          </div>
        </AvatarPicker>
      </template>
    </OnboardingHeader>

    <form class="flex flex-col gap-4" @submit.prevent>
      <!-- Name fields -->
      <div class="grid grid-cols-1 gap-4 min-[360px]:grid-cols-2">
        <FormField v-slot="{ componentField }" name="firstName">
          <FormItem>
            <FormLabel>{{ t('onboarding.profile.firstName') }}</FormLabel>
            <FormControl>
              <Input
                v-bind="componentField"
                :placeholder="t('onboarding.profile.firstNamePlaceholder')"
                autofocus
              />
            </FormControl>
            <FormMessage />
          </FormItem>
        </FormField>

        <FormField v-slot="{ componentField }" name="lastName">
          <FormItem>
            <FormLabel>{{ t('onboarding.profile.lastName') }}</FormLabel>
            <FormControl>
              <Input
                v-bind="componentField"
                :placeholder="t('onboarding.profile.lastNamePlaceholder')"
              />
            </FormControl>
            <FormMessage />
          </FormItem>
        </FormField>
      </div>

      <!-- Username -->
      <div class="flex flex-col gap-2">
        <label for="alias" class="text-sm font-medium leading-none">
          {{ t('onboarding.alias.label') }}
        </label>
        <AliasInput
          id="alias"
          :model-value="aliasInput"
          :status="aliasStatus"
          :domain="domain"
          :invalid="!!aliasError"
          :disabled="uploading"
          :placeholder="t('onboarding.alias.placeholder')"
          @update:model-value="onAliasInput"
        />
        <p v-if="aliasError" class="text-sm font-medium text-destructive">
          {{ aliasError }}
        </p>
        <p v-else class="text-xs text-muted-foreground">
          {{ t('onboarding.alias.hint') }}
        </p>
      </div>
    </form>
  </div>
</template>
