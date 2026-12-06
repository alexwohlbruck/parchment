<script setup lang="ts">
import { h, onMounted, ref } from 'vue'
import dayjs from 'dayjs'
import localizedFormat from 'dayjs/plugin/localizedFormat'
import { ColumnDef } from '@tanstack/vue-table'
import { Permission } from '@/types/auth.types'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { AppRoute } from '@/router/app-route'

import { useUserService } from '@/services/auth/user.service'

import DataTable from '@/components/ui/data-table/DataTable.vue'
import { plainCode } from '@/components/ui/data-table/cells'
import { Code } from '@/components/ui/code'
import { SettingsSection } from '@/components/settings'
const { t } = useI18n()

dayjs.extend(localizedFormat)

const router = useRouter()
const userService = useUserService()
const permissions = ref<Permission[]>([])

const columns: ColumnDef<Permission>[] = [
  {
    header: 'ID',
    meta: { compact: 'subtitle', compactCell: ({ row }) => plainCode(row.original.id) },
    cell: ({ row }) => h(Code, {}, row.original.id),
  },
  {
    header: 'Name',
    accessorKey: 'name',
    meta: { compact: 'title' },
  },
]

function onRowClick(permission: Permission) {
  router.push({ name: AppRoute.PERMISSION_DETAIL, params: { id: permission.id } })
}

async function getPermissions() {
  permissions.value = await userService.getPermissions()
}

onMounted(getPermissions)
</script>

<template>
  <SettingsSection
    id="permissions"
    :title="t('settings.users.permissions.title')"
    :frame="false"
  >
    <DataTable
      class="w-full"
      :columns="columns"
      :data="permissions"
      :page-size="10"
      :on-row-click="onRowClick"
    />
  </SettingsSection>
</template>
