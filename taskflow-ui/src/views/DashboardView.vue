<template>
  <div v-loading="loading" class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">仪表盘</h2>
        <div class="page-subtitle">任务调度与执行概览</div>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-row :gutter="16">
      <el-col
        v-for="card in cards"
        :key="card.title"
        :xs="24"
        :sm="12"
        :md="8"
        :lg="4"
        class="stat-col"
      >
        <StatCard v-bind="card" />
      </el-col>
    </el-row>

    <el-card class="table-card" shadow="never">
      <template #header>
        <span>近 7 天执行趋势</span>
      </template>
      <TrendChart :points="trend" />
    </el-card>

    <el-card class="table-card" shadow="never">
      <template #header>
        <div class="card-header">
          <span>最近执行</span>
          <el-button link type="primary" @click="goExecutions">查看全部</el-button>
        </div>
      </template>
      <el-table :data="overview?.recentExecutions || []" size="small">
        <el-table-column label="执行 ID" min-width="130">
          <template #default="{ row }">
            <span class="mono" :title="row.executionId">{{ shortId(row.executionId) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="jobName" label="任务名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusTag :status="row.executeStatus" />
          </template>
        </el-table-column>
        <el-table-column label="Worker" width="120">
          <template #default="{ row }">{{ row.workerId || '-' }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="100">
          <template #default="{ row }">{{ formatDuration(row.durationMs) }}</template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getDashboardOverview, getDashboardTrend } from '../api/dashboard'
import StatCard from '../components/StatCard.vue'
import StatusTag from '../components/StatusTag.vue'
import TrendChart from '../components/TrendChart.vue'
import type { DashboardOverview, TrendPoint } from '../types/api'
import { formatDateTime, formatDuration, shortId } from '../utils/format'

const router = useRouter()
const loading = ref(false)
const overview = ref<DashboardOverview | null>(null)
const trend = ref<TrendPoint[]>([])

const cards = computed(() => {
  const data = overview.value
  return [
    {
      title: '任务总数',
      value: data?.totalJobs ?? 0,
      hint: `启用 ${data?.enabledJobs ?? 0}`
    },
    {
      title: '今日成功',
      value: data?.todaySuccess ?? 0,
      color: '#67c23a'
    },
    {
      title: '今日失败',
      value: data?.todayFailed ?? 0,
      hint: `超时 ${data?.todayTimeout ?? 0}`,
      color: '#f56c6c'
    },
    {
      title: '运行中',
      value: data?.runningExecutions ?? 0,
      hint: `等待重试 ${data?.waitingRetryExecutions ?? 0}`,
      color: '#409eff'
    },
    {
      title: '在线 Worker',
      value: data?.onlineWorkers ?? 0,
      hint: `总节点 ${data?.totalWorkers ?? 0}`,
      color: '#67c23a'
    },
    {
      title: '待投递 Outbox',
      value: data?.pendingOutbox ?? 0,
      color: '#e6a23c'
    }
  ]
})

async function load() {
  loading.value = true
  try {
    const [dashboard, points] = await Promise.all([
      getDashboardOverview(),
      getDashboardTrend(7)
    ])
    overview.value = dashboard
    trend.value = points
  } catch {
    // 错误提示已在 http 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function goExecutions() {
  router.push('/executions')
}

onMounted(load)
</script>

<style scoped>
.stat-col {
  display: flex; /* 让同一行的 el-col 拉伸，内部卡片自动等高 */
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
