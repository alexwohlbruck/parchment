<script setup lang="ts">
import ReportList from '@/components/moderation/ReportList.vue'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'

const authService = useAuthService()
</script>

<template>
  <ReportList v-if="authService.hasPermission(PermissionId.MODERATION_MANAGE)" />
</template>
