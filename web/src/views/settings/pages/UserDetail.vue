<script setup lang="ts">
import { SearchInput } from '@/components/ui/search-input'
import { apiErrorMessage } from '@/lib/network-errors'
import { h, ref, onMounted, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import dayjs from 'dayjs'
import localizedFormat from 'dayjs/plugin/localizedFormat'
import { AppRoute } from '@/router/app-route'
import { useUserService } from '@/services/auth/user.service'
import { useAppService } from '@/services/app.service'
import { useAuthService } from '@/services/auth/auth.service'
import { useAuthStore } from '@/stores/auth.store'
import { useSubscriptionService } from '@/services/subscription/subscription.service'
import { PermissionId, type Permission, type Role, type UserDetail } from '@/types/auth.types'
import type { UserBilling } from '@server/types/subscription.types'
import { fullName } from '@/lib/identity/display-name'
import type { ColumnDef } from '@tanstack/vue-table'

import UserEditForm from '@/components/admin/UserEditForm.vue'
import AdminDetailLayout from '@/components/admin/AdminDetailLayout.vue'
import { useAdminUserActions } from '@/components/admin/user-actions'
import { H3, Caption } from '@/components/ui/typography'
import { Button } from '@/components/ui/button'
import Badge from '@/components/ui/badge/Badge.vue'
import { Card } from '@/components/ui/card'
import Avatar from '@/components/ui/avatar/Avatar.vue'
import AvatarImage from '@/components/ui/avatar/AvatarImage.vue'
import { Code } from '@/components/ui/code'
import { Separator } from '@/components/ui/separator'
import { Spinner } from '@/components/ui/spinner'
import DataTable from '@/components/ui/data-table/DataTable.vue'
import { plainCode } from '@/components/ui/data-table/cells'
import {
  ExternalLinkIcon,
  Trash2Icon,
  PencilIcon,
  EyeIcon,
} from 'lucide-vue-next'

dayjs.extend(localizedFormat)

const route = useRoute()
const router = useRouter()
const appService = useAppService()
const authService = useAuthService()
const authStore = useAuthStore()
const userService = useUserService()
const subscriptionService = useSubscriptionService()
const userActions = useAdminUserActions()
let userId = route.params.id as string

const user = ref<UserDetail | null>(null)
const allRoles = ref<Role[]>([])
const billing = ref<UserBilling | null>(null)
const billingLoading = ref(false)
const loading = ref(true)

const isCurrentUser = computed(() => authStore.me?.id === userId)
const isDev = import.meta.env.DEV
const permissionSearch = ref('')

const permissionColumns: ColumnDef<Permission>[] = [
  {
    header: 'ID',
    meta: { compact: 'subtitle', compactCell: ({ row }) => plainCode(row.original.id) },
    cell: ({ row }) => h(Code, {}, () => row.original.id),
  },
  {
    header: 'Name',
    accessorKey: 'name',
    meta: { compact: 'title' },
  },
]

const filteredPermissions = computed(() => {
  const q = permissionSearch.value.toLowerCase()
  if (!q || !user.value?.permissions) return user.value?.permissions ?? []
  return user.value.permissions.filter(
    p => p.id.toLowerCase().includes(q) || p.name.toLowerCase().includes(q),
  )
})

async function loadUser() {
  loading.value = true
  try {
    const [userData, roles] = await Promise.all([
      userService.getUser(userId),
      userService.getRoles(),
    ])
    user.value = userData
    allRoles.value = roles
  } finally {
    loading.value = false
  }
}

async function loadBilling() {
  if (!subscriptionService.billingEnabled.value) return
  billingLoading.value = true
  try {
    billing.value = await userService.getUserBilling(userId)
  } catch {
    // Billing info is non-critical — silently ignore
  } finally {
    billingLoading.value = false
  }
}

async function editUser() {
  if (!user.value) return

  const result = await appService.componentDialog({
    component: UserEditForm,
    props: {
      initialValues: {
        firstName: user.value.firstName,
        lastName: user.value.lastName,
        email: user.value.email,
        roles: user.value.roles.map(r => r.id),
      },
      roles: allRoles.value,
    },
    title: `Edit ${fullName(user.value)}`,
    continueText: 'Save',
  })

  if (!result) return

  try {
    await userService.updateUser(userId, result)
    user.value = await userService.getUser(userId)
    appService.toast.success('User updated')
  } catch (error) {
    appService.toast.error(apiErrorMessage(error, 'Failed to update user'), { cause: error })
  }
}

async function deleteUser() {
  if (user.value && (await userActions.deleteUser(user.value))) {
    router.push({ name: AppRoute.USERS })
  }
}

function impersonate() {
  if (user.value) void userActions.impersonate(user.value)
}

function formatCurrency(amount: number, currency: string) {
  return new Intl.NumberFormat('en-US', {
    style: 'currency',
    currency: currency.toUpperCase(),
    minimumFractionDigits: 0,
  }).format(amount / 100)
}

watch(
  () => route.params.id,
  (newId) => {
    if (newId && newId !== userId) {
      userId = newId as string
      billing.value = null
      loadUser()
      loadBilling()
    }
  },
)

onMounted(() => {
  loadUser()
  // Load billing info independently so the user detail appears instantly
  loadBilling()
})
</script>

<template>
  <AdminDetailLayout
    :loading="loading"
    :found="!!user"
    not-found-title="User not found"
    :back="{ name: AppRoute.USERS }"
  >
    <template v-if="user" #header>
      <div class="flex items-center gap-4 min-w-0">
        <Avatar class="size-14 shrink-0">
          <AvatarImage :src="user.picture || ''" />
        </Avatar>
        <div class="flex-1 min-w-0">
          <H3 class="truncate">{{ fullName(user) }}</H3>
          <Caption class="text-muted-foreground">{{ user.email }}</Caption>
          <Caption v-if="user.alias" class="text-muted-foreground">
            @{{ user.alias }}
          </Caption>
        </div>
        <div class="flex gap-2 shrink-0">
          <Button
            v-if="authService.hasPermission(PermissionId.USERS_UPDATE)"
            variant="outline"
            size="sm"
            :icon="PencilIcon"
            @click="editUser"
          >
            Edit
          </Button>
          <Button
            v-if="isDev && !isCurrentUser"
            variant="outline"
            size="sm"
            :icon="EyeIcon"
            @click="impersonate"
          >
            Impersonate
          </Button>
          <Button
            v-if="
              authService.hasPermission(PermissionId.USERS_DELETE) &&
              !isCurrentUser
            "
            variant="destructive-outline"
            size="sm"
            :icon="Trash2Icon"
            @click="deleteUser"
          >
            Delete
          </Button>
        </div>
      </div>
    </template>

    <template v-if="user">
      <!-- Info -->
      <Card class="p-4">
        <div class="grid grid-cols-2 gap-4 text-sm">
          <div>
            <Caption class="text-muted-foreground">ID</Caption>
            <Code>{{ user.id }}</Code>
          </div>
          <div>
            <Caption class="text-muted-foreground">Created</Caption>
            <p>
              {{ user.createdAt ? dayjs(user.createdAt).format('LL') : '—' }}
            </p>
          </div>
          <div>
            <Caption class="text-muted-foreground">Sessions</Caption>
            <p>{{ user.sessionCount }}</p>
          </div>
        </div>
      </Card>

      <!-- Roles -->
      <div>
        <h5 class="mb-2">Roles</h5>
        <div class="flex flex-wrap gap-2">
          <Badge v-for="role in user.roles" :key="role.id" variant="outline">
            {{ role.name }}
          </Badge>
          <Badge v-if="user.roles.length === 0" variant="secondary">
            No roles
          </Badge>
        </div>
      </div>

      <!-- Permissions -->
      <div>
        <div class="flex items-center justify-between mb-2">
          <h5>Effective permissions</h5>
          <Caption class="text-muted-foreground">
            {{ user.permissions.length }} permissions
          </Caption>
        </div>
        <div v-if="user.permissions.length > 0" class="flex flex-col gap-2">
          <SearchInput v-model="permissionSearch" placeholder="Filter permissions..." input-class="h-8 text-sm" />
          <DataTable
            :columns="permissionColumns"
            :data="filteredPermissions"
            :page-size="10"
          />
        </div>
        <Caption v-else class="text-muted-foreground">
          No permissions
        </Caption>
      </div>

      <!-- Subscription (billing enabled only) -->
      <template v-if="subscriptionService.billingEnabled.value">
        <Separator />

        <!-- Billing loading state -->
        <div v-if="billingLoading" class="flex items-center gap-2 py-4">
          <Spinner class="size-4" />
          <Caption class="text-muted-foreground"
            >Loading billing info...</Caption
          >
        </div>

        <template v-else-if="billing">
          <div>
            <h5 class="mb-3">Subscription</h5>
            <Card v-if="billing.subscription" class="p-4">
              <div class="flex items-center justify-between mb-3">
                <div class="flex items-center gap-2">
                  <Badge>{{ billing.subscription.productName }}</Badge>
                  <Badge
                    :variant="
                      billing.subscription.status === 'active'
                        ? 'default'
                        : 'secondary'
                    "
                  >
                    {{ billing.subscription.status }}
                  </Badge>
                </div>
                <span class="text-sm font-medium">
                  {{
                    formatCurrency(
                      billing.subscription.amount,
                      billing.subscription.currency,
                    )
                  }}/{{ billing.subscription.interval }}
                </span>
              </div>
              <div class="grid grid-cols-2 gap-3 text-sm">
                <div v-if="billing.subscription.startedAt">
                  <Caption class="text-muted-foreground">Started</Caption>
                  <p>
                    {{ dayjs(billing.subscription.startedAt).format('LL') }}
                  </p>
                </div>
                <div v-if="billing.subscription.currentPeriodEnd">
                  <Caption class="text-muted-foreground"
                    >Current period ends</Caption
                  >
                  <p>
                    {{
                      dayjs(billing.subscription.currentPeriodEnd).format('LL')
                    }}
                  </p>
                </div>
              </div>
              <div
                v-if="billing.subscription.cancelAtPeriodEnd"
                class="mt-3 text-sm text-amber-600 dark:text-amber-400"
              >
                Cancels at end of current period
              </div>
            </Card>
            <Caption v-else class="text-muted-foreground">
              No active subscription
            </Caption>
          </div>

          <!-- Order history -->
          <div v-if="billing.orders.length > 0">
            <h5 class="mb-3">Order history</h5>
            <Card class="p-0 overflow-hidden">
              <table class="w-full text-sm">
                <thead>
                  <tr
                    class="border-b text-left text-muted-foreground"
                  >
                    <th class="px-4 py-2 font-medium">Date</th>
                    <th class="px-4 py-2 font-medium">Reason</th>
                    <th class="px-4 py-2 font-medium text-right">Amount</th>
                    <th class="px-4 py-2 font-medium">Status</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="order in billing.orders"
                    :key="order.id"
                    class="border-b last:border-0"
                  >
                    <td class="px-4 py-2">
                      {{
                        order.createdAt
                          ? dayjs(order.createdAt).format('ll')
                          : '—'
                      }}
                    </td>
                    <td class="px-4 py-2">
                      {{ order.billingReason ?? '—' }}
                    </td>
                    <td class="px-4 py-2 text-right">
                      {{ formatCurrency(order.amount, order.currency) }}
                    </td>
                    <td class="px-4 py-2">
                      <Badge variant="outline" class="text-xs">
                        {{ order.status }}
                      </Badge>
                    </td>
                  </tr>
                </tbody>
              </table>
            </Card>
          </div>

          <!-- Portal link -->
          <div v-if="billing.portalUrl">
            <Button
              variant="outline"
              size="sm"
              as="a"
              :href="billing.portalUrl"
              target="_blank"
            >
              <ExternalLinkIcon class="size-4 mr-2" />
              Open customer portal
            </Button>
          </div>
        </template>
      </template>
    </template>
  </AdminDetailLayout>
</template>
