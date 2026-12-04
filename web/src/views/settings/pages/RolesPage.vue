<script setup lang="ts">
import RoleTable from '@/components/admin/RoleTable.vue'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'

const authService = useAuthService()
</script>

<template>
  <RoleTable v-if="authService.hasPermission(PermissionId.ROLES_READ)" />
</template>
