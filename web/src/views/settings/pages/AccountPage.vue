<script setup lang="ts">
import { ref, computed, markRaw } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAuthStore } from '@/stores/auth.store'
import { storeToRefs } from 'pinia'
import { useAuthService } from '@/services/auth/auth.service'
import { useUserService } from '@/services/auth/user.service'
import { Avatar, AvatarImage } from '@/components/ui/avatar'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { SettingsSection } from '@/components/settings'
import { toast } from '@/lib/toast'
import { Camera, Check, Pencil, Trash2 } from 'lucide-vue-next'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import AvatarPicker from '@/components/profile/AvatarPicker.vue'
import PasskeyList from '@/components/auth/PasskeyList.vue'
import SessionList from '@/components/auth/SessionList.vue'
import IdentitySettings from '@/components/identity/IdentitySettings.vue'
import BillingSection from '@/components/subscription/BillingSection.vue'
import DataExportSection from '@/components/data-export/DataExportSection.vue'
import LibraryImportSection from '@/components/library/import/LibraryImportSection.vue'
import BlockedSection from '@/components/moderation/BlockedSection.vue'
import DeleteAccountSection from '@/components/auth/DeleteAccountSection.vue'

const authService = useAuthService()
const authStore = useAuthStore()
const userService = useUserService()

const { me } = storeToRefs(authStore)
const { t } = useI18n()

const isSavingPhoto = ref(false)

async function savePhoto(change: () => Promise<string | null>) {
  if (!me.value) return
  isSavingPhoto.value = true
  try {
    const picture = await change()
    authStore.updateUser({ ...me.value, picture: picture ?? undefined })
  } catch {
    toast.error(t('profilePhoto.saveFailed'))
  } finally {
    isSavingPhoto.value = false
  }
}

function uploadPhoto(image: Blob) {
  return savePhoto(async () => (await userService.uploadAvatar(image)).picture)
}

function removePhoto() {
  return savePhoto(async () => {
    await userService.deleteAvatar()
    return null
  })
}

function photoMenu(choose: () => void): MenuItemDefinition[] {
  return [
    { type: 'item', label: t('profilePhoto.change'), icon: markRaw(Camera), onSelect: choose },
    {
      type: 'item',
      label: t('profilePhoto.remove'),
      icon: markRaw(Trash2),
      variant: 'destructive',
      onSelect: removePhoto,
    },
  ]
}

const isEditingName = ref(false)
const isSavingName = ref(false)
const firstNameInput = ref('')
const lastNameInput = ref('')

const displayName = computed(() => {
  if (!me.value) return ''
  const first = me.value.firstName ?? ''
  const last = me.value.lastName ?? ''
  const joined = `${first} ${last}`.trim()
  return joined.length > 0 ? joined : t('settings.account.user.setName')
})

const nameDirty = computed(() => {
  return (
    firstNameInput.value !== (me.value?.firstName ?? '') ||
    lastNameInput.value !== (me.value?.lastName ?? '')
  )
})

const nameValid = computed(() => {
  // Require at least one non-empty field. Both may have up to 64 chars.
  const f = firstNameInput.value.trim()
  const l = lastNameInput.value.trim()
  if (f.length === 0 && l.length === 0) return false
  if (f.length > 64 || l.length > 64) return false
  return true
})

function startEditName() {
  firstNameInput.value = me.value?.firstName ?? ''
  lastNameInput.value = me.value?.lastName ?? ''
  isEditingName.value = true
}

function cancelEditName() {
  isEditingName.value = false
}

async function saveName() {
  if (!nameValid.value || !nameDirty.value) return
  isSavingName.value = true
  try {
    await userService.updateMyProfile({
      firstName: firstNameInput.value.trim() || null,
      lastName: lastNameInput.value.trim() || null,
    })
    // Reflect the change locally — authStore.me is the single source of
    // truth consumed by this screen, the account dropdown, and any
    // friend-facing display.
    if (me.value) {
      authStore.updateUser({
        ...me.value,
        firstName: firstNameInput.value.trim() || undefined,
        lastName: lastNameInput.value.trim() || undefined,
      })
    }
    isEditingName.value = false
    toast.success(t('general.saved'))
  } catch (err) {
    toast.error(t('settings.account.user.nameFailed'), {
      description: err instanceof Error ? err.message : undefined,
      cause: err,
    })
  } finally {
    isSavingName.value = false
  }
}
</script>

<template>
  <div class="flex flex-col gap-4">
    <template v-if="me">
      <SettingsSection id="user" :title="$t('settings.account.user.title')">
        <div class="flex items-center gap-2 w-full">
          <AvatarPicker v-slot="{ choose }" @crop="uploadPhoto">
            <ResponsiveDropdown v-if="me.picture" :items="photoMenu(choose)">
              <template #trigger="{ open }">
                <button
                  type="button"
                  class="rounded-[28%] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring disabled:opacity-50"
                  :aria-label="t('profilePhoto.edit')"
                  :disabled="isSavingPhoto"
                  @click="open"
                >
                  <Avatar size="sm">
                    <AvatarImage :src="me.picture" :alt="me.email" />
                  </Avatar>
                </button>
              </template>
            </ResponsiveDropdown>
            <Button
              v-else
              size="icon"
              variant="outline"
              class="rounded-[28%]"
              :icon="Camera"
              :loading="isSavingPhoto"
              :aria-label="t('profilePhoto.add')"
              @click="choose"
            />
          </AvatarPicker>

          <!-- View mode -->
          <div v-if="!isEditingName" class="flex items-center gap-2 flex-1">
            <div class="flex flex-col text-nowrap">
              <span class="text-sm font-semibold leading-4">
                {{ displayName }}
              </span>
              <span class="text-xs text-muted-foreground leading-4">
                {{ me.email }}
              </span>
            </div>
            <Button
              size="icon"
              variant="ghost"
              :icon="Pencil"
              :aria-label="t('general.edit')"
              @click="startEditName"
            />
          </div>

          <!-- Edit mode -->
          <div v-else class="flex flex-wrap items-center gap-2 flex-1">
            <Input
              v-model="firstNameInput"
              :aria-label="t('onboarding.profile.firstName')"
              :placeholder="t('onboarding.profile.firstName')"
              class="w-32"
              :disabled="isSavingName"
              @keyup.enter="saveName"
              @keyup.escape="cancelEditName"
            />
            <Input
              v-model="lastNameInput"
              :aria-label="t('onboarding.profile.lastName')"
              :placeholder="t('onboarding.profile.lastName')"
              class="w-32"
              :disabled="isSavingName"
              @keyup.enter="saveName"
              @keyup.escape="cancelEditName"
            />
            <Button
              size="sm"
              :label="t('general.save')"
              :disabled="!nameValid || !nameDirty || isSavingName"
              @click="saveName"
            >
              <Spinner v-if="isSavingName" class="h-4 w-4" />
              <Check v-else class="h-4 w-4" />
            </Button>
            <Button
              size="sm"
              variant="outline"
              :disabled="isSavingName"
              @click="cancelEditName"
            >
              {{ t('general.cancel') }}
            </Button>
          </div>

          <Button
            v-if="!isEditingName"
            variant="destructive-outline"
            @click="authService.confirmAndSignOut()"
          >
            {{ t('palette.commands.signOut.name') }}
          </Button>
        </div>
      </SettingsSection>

      <BillingSection />

      <IdentitySettings />

      <SessionList />

      <PasskeyList />

      <LibraryImportSection />

      <DataExportSection />
      <BlockedSection />
      <DeleteAccountSection />
    </template>
  </div>
</template>
