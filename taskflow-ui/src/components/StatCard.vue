<template>
  <el-card shadow="hover" class="stat-card">
    <div class="stat-title">{{ title }}</div>
    <div class="stat-value" :style="{ color: color || '#303133' }">{{ value }}</div>
    <!-- 没有 hint 时也渲染占位，保证所有统计卡片高度一致 -->
    <div class="stat-hint">{{ hint || '' }}</div>
  </el-card>
</template>

<script setup lang="ts">
defineProps<{
  title: string
  value: number | string
  hint?: string
  color?: string
}>()
</script>

<style scoped>
.stat-card {
  width: 100%;
  border-radius: 8px;
}

.stat-title {
  font-size: 13px;
  color: #909399;
}

.stat-value {
  margin-top: 8px;
  font-size: 28px;
  font-weight: 700;
  line-height: 1.2;
}

.stat-hint {
  margin-top: 6px;
  min-height: 18px; /* 固定提示行高度，避免有/无 hint 的卡片高低不一 */
  font-size: 12px;
  line-height: 18px;
  color: #909399;
}
</style>
