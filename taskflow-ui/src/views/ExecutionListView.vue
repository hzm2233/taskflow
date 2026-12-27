<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">执行记录</h2>
        <div class="page-subtitle">查询执行详情、日志，并对失败/超时执行手动重试</div>
      </div>
      <el-button :loading="loading" @click="load">刷新</el-button>
    </div>

    <el-card class="filter-card" shadow="never">
      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="任务 ID">
          <el-input v-model="filters.jobId" clearable style="width: 120px" />
        </el-form-item>
        <el-form-item label="执行 ID">
          <el-input v-model="filters.executionId" clearable style="width: 260px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.executeStatus" clearable placeholder="全部" style="width: 140px">
            <el-option
              v-for="option in statusOptions"
              :key="option.value"
              :label="option.label"
              :value="option.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="时间范围">
          <el-date-picker
            v-model="filters.range"
            type="datetimerange"
            value-format="YYYY-MM-DDTHH:mm:ss"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            style="width: 360px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="search">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="table-card" shadow="never">
      <el-table v-loading="loading" :data="executions" size="small">
        <el-table-column label="执行 ID" min-width="140">
          <template #default="{ row }">
            <span class="mono" :title="row.executionId">{{ shortId(row.executionId) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="jobId" label="任务 ID" width="90" />
        <el-table-column prop="jobName" label="任务名称" min-width="150" show-overflow-tooltip />
        <el-table-column label="触发方式" width="110">
          <template #default="{ row }">{{ triggerLabel(row.triggerType) }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusTag :status="row.executeStatus" />
          </template>
        </el-table-column>
        <el-table-column label="Worker" width="120">
          <template #default="{ row }">{{ row.workerId || '-' }}</template>
        </el-table-column>
        <el-table-column label="重试" width="80">
          <template #default="{ row }">{{ row.retryCount }}/{{ row.maxRetry }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="100">
          <template #default="{ row }">{{ formatDuration(row.durationMs) }}</template>
        </el-table-column>
        <el-table-column label="创建时间" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="160" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row)">详情</el-button>
            <el-button
              v-if="row.executeStatus === 'FAILED' || row.executeStatus === 'TIMEOUT'"
              link
              type="warning"
              @click="retry(row)"
            >
              重试
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="onSizeChange"
          @current-change="load"
        />
      </div>
    </el-card>

    <el-drawer v-model="drawerVisible" title="执行详情" size="760px" destroy-on-close>
      <div v-loading="detailLoading">
        <template v-if="detail">
          <el-descriptions :column="2" border size="small">
            <el-descriptions-item label="执行 ID" :span="2">
              <span class="mono">{{ detail.executionId }}</span>
            </el-descriptions-item>
            <el-descriptions-item label="任务">
              {{ detail.jobId }} / {{ detail.jobName }}
            </el-descriptions-item>
            <el-descriptions-item label="Handler">{{ detail.handlerName }}</el-descriptions-item>
            <el-descriptions-item label="状态">
              <StatusTag :status="detail.executeStatus" />
            </el-descriptions-item>
            <el-descriptions-item label="触发方式">
              {{ triggerLabel(detail.triggerType) }}
            </el-descriptions-item>
            <el-descriptions-item label="Worker">{{ detail.workerId || '-' }}</el-descriptions-item>
            <el-descriptions-item label="重试次数">
              {{ detail.retryCount }} / {{ detail.maxRetry }}
            </el-descriptions-item>
            <el-descriptions-item label="计划时间">
              {{ formatDateTime(detail.scheduledTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="开始时间">
              {{ formatDateTime(detail.startTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="结束时间">
              {{ formatDateTime(detail.endTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="耗时">
              {{ formatDuration(detail.durationMs) }}
            </el-descriptions-item>
            <el-descriptions-item label="Deadline">
              {{ formatDateTime(detail.deadlineTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="下次重试">
              {{ formatDateTime(detail.nextRetryTime) }}
            </el-descriptions-item>
            <el-descriptions-item label="父执行" :span="2">
              <span class="mono">{{ detail.parentExecutionId || '-' }}</span>
            </el-descriptions-item>
          </el-descriptions>

          <div v-if="detail.errorMessage" class="error-block">{{ detail.errorMessage }}</div>

          <h4 class="log-title">执行日志</h4>
          <div class="log-panel">
            <el-table :data="logs" size="small">
              <el-table-column prop="attemptNo" label="#" width="50" />
              <el-table-column prop="logType" label="类型" width="90" />
              <el-table-column prop="logLevel" label="级别" width="80" />
              <el-table-column prop="logContent" label="内容" min-width="320" show-overflow-tooltip />
              <el-table-column label="时间" width="150">
                <template #default="{ row }">{{ formatDateTime(row.createTime) }}</template>
              </el-table-column>
            </el-table>
          </div>
        </template>
        <el-empty v-else-if="!detailLoading" description="暂无执行详情" />
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getExecution,
  getExecutionLogs,
  pageExecutions,
  retryExecution
} from '../api/execution'
import StatusTag from '../components/StatusTag.vue'
import type {
  Execution,
  ExecutionLog,
  ExecutionPageQuery,
  ExecutionStatus,
  TriggerType
} from '../types/api'
import { formatDateTime, formatDuration, shortId } from '../utils/format'

const loading = ref(false)
const executions = ref<Execution[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)

const filters = reactive<{
  jobId: string
  executionId: string
  executeStatus: ExecutionStatus | ''
  range: string[] | null
}>({
  jobId: '',
  executionId: '',
  executeStatus: '',
  range: null
})

const drawerVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<Execution | null>(null)
const logs = ref<ExecutionLog[]>([])

const statusOptions: Array<{ label: string; value: ExecutionStatus }> = [
  { label: '等待中', value: 'WAITING' },
  { label: '已派发', value: 'DISPATCHED' },
  { label: '运行中', value: 'RUNNING' },
  { label: '等待重试', value: 'WAITING_RETRY' },
  { label: '成功', value: 'SUCCESS' },
  { label: '失败', value: 'FAILED' },
  { label: '超时', value: 'TIMEOUT' }
]

function triggerLabel(triggerType: TriggerType): string {
  const map: Record<string, string> = {
    CRON: '定时',
    MANUAL: '手动',
    MANUAL_RETRY: '手动重试'
  }
  return map[triggerType] || triggerType
}

/**
 * 组装查询参数：只把有值的过滤条件传给后端；
 * 时间范围使用 ISO-8601（YYYY-MM-DDTHH:mm:ss），与后端 @DateTimeFormat 对应。
 */
async function load() {
  loading.value = true
  try {
    const params: ExecutionPageQuery = { page: page.value, size: size.value }
    const jobId = Number(filters.jobId)
    if (filters.jobId && !Number.isNaN(jobId)) {
      params.jobId = jobId
    }
    if (filters.executionId.trim()) {
      params.executionId = filters.executionId.trim()
    }
    if (filters.executeStatus) {
      params.executeStatus = filters.executeStatus
    }
    if (filters.range && filters.range.length === 2) {
      params.startTime = filters.range[0]
      params.endTime = filters.range[1]
    }

    const result = await pageExecutions(params)
    executions.value = result.records
    total.value = result.total
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function search() {
  page.value = 1
  load()
}

function resetFilters() {
  filters.jobId = ''
  filters.executionId = ''
  filters.executeStatus = ''
  filters.range = null
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

/**
 * 打开详情抽屉：并行获取执行详情与日志，两个接口互不依赖。
 */
async function openDetail(row: Execution) {
  drawerVisible.value = true
  detailLoading.value = true
  detail.value = null
  logs.value = []
  try {
    const [execution, executionLogs] = await Promise.all([
      getExecution(row.executionId),
      getExecutionLogs(row.executionId, 1000)
    ])
    detail.value = execution
    logs.value = executionLogs
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    detailLoading.value = false
  }
}

/**
 * 手动重试：后端创建新的 MANUAL_RETRY 执行，原执行保留为审计链父节点。
 */
async function retry(row: Execution) {
  try {
    await ElMessageBox.confirm(`确定手动重试执行 ${row.executionId}？`, '提示', {
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    const result = await retryExecution(row.executionId)
    ElMessage.success(`已创建重试执行：${result.executionId}`)
    await load()
  } catch {
    // 错误提示由 http 拦截器统一处理
  }
}

onMounted(load)
</script>

<style scoped>
.log-title {
  margin: 18px 0 8px;
  font-size: 14px;
}
</style>
