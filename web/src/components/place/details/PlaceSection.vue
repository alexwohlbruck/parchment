<script setup lang="ts">
import { Card, CardContent } from '@/components/ui/card'
</script>

<template>
  <Card>
    <CardContent class="p-3">
      <div class="space-y-3">
        <slot name="main" />
      </div>
    </CardContent>
  </Card>
</template>
