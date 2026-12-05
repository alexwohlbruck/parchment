<script setup lang="ts">
import { apiErrorMessage } from '@/lib/network-errors'
import { h, ref, computed, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { ColumnDef } from '@tanstack/vue-table'
import { AppRoute } from '@/router/app-route'
import { useUserService } from '@/services/auth/user.service'
import { useAppService } from '@/services/app.service'
import { useAuthService } from '@/services/auth/auth.service'
import { fullName } from '@/lib/identity/display-name'
import { PermissionId, type Permission, type RoleDetail } from '@/types/auth.types'

import AdminDetailLayout from '@/components/admin/AdminDetailLayout.vue'
import AdminChecklist, { type AdminChecklistItem } from '@/components/admin/AdminChecklist.vue'
import { useAdminRoleActions } from '@/components/admin/role-actions'
import { H3, Caption } from '@/components/ui/typography'
import { Button } from '@/components/ui/button'
import Badge from '@/components/ui/badge/Badge.vue'
import Avatar from '@/components/ui/avatar/Avatar.vue'
import AvatarImage from '@/components/ui/avatar/AvatarImage.vue'
import DataTable from '@/components/ui/data-table/DataTable.vue'
import { PencilIcon, Trash2Icon } from 'lucide-vue-next'

const route = useRoute()
const router = useRouter()
const appService = useAppService()
const authService = useAuthService()
const userService = useUserService()
const { deleteRole: confirmDeleteRole } = useAdminRoleActions()
let roleId = route.params.id as string

const role = ref<RoleDetail | null>(null)
const allPermissions = ref<Permission[]>([])
const loading = ref(true)
const saving = ref(false)

const isSystem = computed(() => role.value?.isDefault ?? true)
const isAdmin = computed(() => roleId === 'admin')

const canWrite = computed(() =>
  authService.hasPermission(PermissionId.ROLES_WRITE),
)
const canDelete = computed(() =>
  authService.hasPermission(PermissionId.ROLES_DELETE),
)

const rolePermissionIds = computed<Set<string>>(() =>
  new Set((role.value?.permissions ?? []).map(p => p.id)),
)

const permissionItems = computed<AdminChecklistItem[]>(() =>
  allPermissions.value.map(perm => ({
    id: perm.id,
    title: perm.name,
    detail: perm.id,
    checked: isAdmin.value || rolePermissionIds.value.has(perm.id),
    locked: isSystem.value || !canWrite.value,
  })),
)

async function loadData() {
  loading.value = true
  try {
    const [roleData, perms] = await Promise.all([
      userService.getRole(roleId),
      userService.getPermissions(),
    ])
    role.value = roleData
    allPermissions.value = perms
  } finally {
    loading.value = false
  }
}

async function togglePermission(permId: string, checked: boolean) {
  if (isSystem.value || !canWrite.value) return

  saving.value = true
  try {
    const current = new Set(rolePermissionIds.value)
    if (checked) {
      current.add(permId)
    } else {
      current.delete(permId)
    }
    await userService.setRolePermissions(roleId, Array.from(current))
    role.value = await userService.getRole(roleId)
  } finally {
    saving.value = false
  }
}

async function deleteRole() {
  if (!role.value || isSystem.value) return
  if (await confirmDeleteRole(role.value, role.value.users.length)) {
    router.push({ name: AppRoute.ROLES })
  }
}

async function editRole() {
  if (!role.value || isSystem.value || !canWrite.value) return

  const { z } = await import('zod')
  const schema = z.object({
    name: z.string().min(1).describe('Name'),
    description: z.string().describe('Description'),
  })

  const result = (await appService.promptForm({
    title: `Edit role`,
    schema,
    initialValues: {
      name: role.value.name,
      description: role.value.description,
    },
  })) as { name: string; description: string } | false

  if (!result) return

  try {
    await userService.updateRole(roleId, result)
    role.value = await userService.getRole(roleId)
    appService.toast.success('Role updated')
  } catch (error) {
    appService.toast.error(apiErrorMessage(error, 'Failed to update role'), { cause: error })
  }
}

type AssignedUser = RoleDetail['users'][number]

const userColumns: ColumnDef<AssignedUser>[] = [
  {
    id: 'avatar',
    cell: ({ row }) =>
      h(Avatar, { class: 'size-8' }, () => [
        h(AvatarImage, { src: row.original.picture || '' }),
      ]),
    meta: { headerClass: 'w-12', compact: 'leading' },
  },
  {
    header: 'Name',
    accessorFn: fullName,
    meta: { compact: 'title' },
  },
  {
    header: 'Email',
    accessorKey: 'email',
    meta: { compact: 'subtitle' },
  },
]

function onUserRowClick(user: AssignedUser) {
  router.push({ name: AppRoute.USER_DETAIL, params: { id: user.id } })
}

watch(
  () => route.params.id,
  (newId) => {
    if (newId && newId !== roleId) {
      roleId = newId as string
      loadData()
    }
  },
)

onMounted(loadData)
</script>

<template>
  <AdminDetailLayout
    :loading="loading"
    :found="!!role"
    not-found-title="Role not found"
    :back="{ name: AppRoute.ROLES }"
  >
    <template v-if="role" #header>
      <div class="flex items-center gap-3">
        <H3 class="truncate">{{ role.name }}</H3>
        <Badge v-if="isSystem" variant="secondary">System</Badge>
      </div>
      <Caption v-if="role.description" class="text-muted-foreground">
        {{ role.description }}
      </Caption>
    </template>

    <template v-if="!isSystem && (canWrite || canDelete)" #actions>
      <Button
        v-if="canWrite"
        variant="outline"
        size="sm"
        :icon="PencilIcon"
        @click="editRole"
      >
        Edit
      </Button>
      <Button
        v-if="canDelete"
        variant="destructive-outline"
        size="sm"
        :icon="Trash2Icon"
        @click="deleteRole"
      >
        Delete
      </Button>
    </template>

    <template v-if="role">
      <div>
        <h5 class="mb-3">Permissions</h5>
        <Caption
          v-if="isAdmin"
          class="text-muted-foreground mb-3 block"
        >
          Administrators have all permissions
        </Caption>
        <Caption
          v-else-if="isSystem"
          class="text-muted-foreground mb-3 block"
        >
          System role permissions cannot be modified
        </Caption>
        <AdminChecklist
          :items="permissionItems"
          :disabled="saving"
          @toggle="togglePermission"
        />
      </div>

      <div v-if="role.users.length > 0">
        <h5 class="mb-3">
          Assigned users
          <Badge variant="secondary" class="ml-2">
            {{ role.users.length }}
          </Badge>
        </h5>
        <DataTable
          :columns="userColumns"
          :data="role.users"
          :page-size="10"
          :on-row-click="onUserRowClick"
        />
      </div>
    </template>
  </AdminDetailLayout>
</template>
