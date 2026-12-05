<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRoute } from 'vue-router'
import { AppRoute } from '@/router/app-route'
import { useUserService } from '@/services/auth/user.service'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId, type PermissionDetail, type Role } from '@/types/auth.types'

import AdminDetailLayout from '@/components/admin/AdminDetailLayout.vue'
import AdminChecklist, { type AdminChecklistItem } from '@/components/admin/AdminChecklist.vue'
import { H3, Caption } from '@/components/ui/typography'
import Badge from '@/components/ui/badge/Badge.vue'
import { Code } from '@/components/ui/code'

const route = useRoute()
const userService = useUserService()
const authService = useAuthService()
let permissionId = route.params.id as string

const permission = ref<PermissionDetail | null>(null)
const allRoles = ref<Role[]>([])
const loading = ref(true)
const saving = ref(false)

const canWrite = computed(() =>
  authService.hasPermission(PermissionId.ROLES_WRITE),
)

const assignedRoleIds = computed<Set<string>>(() =>
  new Set((permission.value?.roles ?? []).map(r => r.id)),
)

const roleItems = computed<AdminChecklistItem[]>(() =>
  allRoles.value.map(role => ({
    id: role.id,
    title: role.name,
    detail: role.description,
    checked: role.id === 'admin' || assignedRoleIds.value.has(role.id),
    locked: role.isDefault || !canWrite.value,
    badge: role.isDefault ? 'System' : undefined,
    to: { name: AppRoute.ROLE_DETAIL, params: { id: role.id } },
  })),
)

async function loadData() {
  loading.value = true
  try {
    const [permData, roles] = await Promise.all([
      userService.getPermission(permissionId),
      userService.getRoles(),
    ])
    permission.value = permData
    allRoles.value = roles
  } finally {
    loading.value = false
  }
}

async function toggleRole(roleId: string, checked: boolean) {
  if (!canWrite.value) return

  saving.value = true
  try {
    // Fetch the role's current permissions
    const role = await userService.getRole(roleId)
    const currentPermIds = role.permissions.map(p => p.id)

    let newPermIds: string[]
    if (checked) {
      newPermIds = [...new Set([...currentPermIds, permissionId])]
    } else {
      newPermIds = currentPermIds.filter(id => id !== permissionId)
    }

    await userService.setRolePermissions(roleId, newPermIds)
    // Reload to get fresh associated roles
    permission.value = await userService.getPermission(permissionId)
  } finally {
    saving.value = false
  }
}

watch(
  () => route.params.id,
  (newId) => {
    if (newId && newId !== permissionId) {
      permissionId = newId as string
      loadData()
    }
  },
)

onMounted(loadData)
</script>

<template>
  <AdminDetailLayout
    :loading="loading"
    :found="!!permission"
    not-found-title="Permission not found"
    :back="{ name: AppRoute.PERMISSIONS_PAGE }"
  >
    <template v-if="permission" #header>
      <H3 class="truncate">{{ permission.name }}</H3>
      <Code class="mt-1">{{ permission.id }}</Code>
    </template>

    <div>
      <h5 class="mb-3">
        Roles
        <Badge variant="secondary" class="ml-2">
          {{ assignedRoleIds.size }}
        </Badge>
      </h5>
      <Caption class="text-muted-foreground mb-3 block">
        Select which roles include this permission. System roles cannot be modified.
      </Caption>
      <AdminChecklist :items="roleItems" :disabled="saving" @toggle="toggleRole" />
    </div>
  </AdminDetailLayout>
</template>
