<script setup lang="ts">
import PermissionTable from '@/components/admin/PermissionTable.vue'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'

const authService = useAuthService()
</script>

<template>
  <PermissionTable v-if="authService.hasPermission(PermissionId.PERMISSIONS_READ)" />
</template>
