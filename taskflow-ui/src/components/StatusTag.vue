<template>
  <el-tag :type="tagType" effect="light" size="small">{{ label }}</el-tag>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ status?: string | null }>()

const labelMap: Record<string, string> = {
  ENABLED: '启用',
  DISABLED: '停用',
  WAITING: '等待中',
  DISPATCHED: '已派发',
  RUNNING: '运行中',
  WAITING_RETRY: '等待重试',
  SUCCESS: '成功',
  FAILED: '失败',
  TIMEOUT: '超时',
  ONLINE: '在线',
  OFFLINE: '离线'
}

const typeMap: Record<string, 'success' | 'info' | 'warning' | 'danger' | 'primary'> = {
  ENABLED: 'success',
  DISABLED: 'info',
  WAITING: 'info',
  DISPATCHED: 'info',
  RUNNING: 'primary',
  WAITING_RETRY: 'warning',
  SUCCESS: 'success',
  FAILED: 'danger',
  TIMEOUT: 'warning',
  ONLINE: 'success',
  OFFLINE: 'info'
}

const label = computed(() => labelMap[props.status || ''] || props.status || '-')
const tagType = computed(() => typeMap[props.status || ''] || 'info')
</script>
