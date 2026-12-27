<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">Worker 节点</h2>
        <div class="page-subtitle">
          在线 {{ onlineCount }} / 共 {{ workers.length }}，状态由 Redis 心跳实时判断
        </div>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card class="table-card" shadow="never">
      <el-table v-loading="loading" :data="workers" size="small">
        <el-table-column prop="workerId" label="Worker ID" min-width="140" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusTag :status="row.workerStatus" />
          </template>
        </el-table-column>
        <el-table-column prop="workerIp" label="IP" min-width="150" />
        <el-table-column prop="workerPort" label="端口" width="100" />
        <el-table-column label="最后心跳" min-width="170">
          <template #default="{ row }">{{ formatDateTime(row.lastHeartbeatTime) }}</template>
        </el-table-column>
        <el-table-column label="注册时间" min-width="170">
          <template #default="{ row }">{{ formatDateTime(row.registerTime) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { listWorkers } from '../api/worker'
import StatusTag from '../components/StatusTag.vue'
import type { Worker } from '../types/api'
import { formatDateTime } from '../utils/format'

const loading = ref(false)
const workers = ref<Worker[]>([])

const onlineCount = computed(
  () => workers.value.filter((worker) => worker.workerStatus === 'ONLINE').length
)

async function load() {
  loading.value = true
  try {
    workers.value = await listWorkers()
  } catch {
    // 错误提示已在 http 拦截器统一处理
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>
