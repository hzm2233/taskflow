<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">任务管理</h2>
        <div class="page-subtitle">创建、启停、立即执行与删除任务</div>
      </div>
      <el-button type="primary" @click="openCreate">新增任务</el-button>
    </div>

    <el-card class="filter-card" shadow="never">
      <el-form :inline="true" class="filter-form" @submit.prevent>
        <el-form-item label="任务名称">
          <el-input
            v-model="filters.keyword"
            placeholder="模糊匹配"
            clearable
            style="width: 220px"
            @keyup.enter="search"
          />
        </el-form-item>
        <el-form-item label="状态">
          <el-select v-model="filters.jobStatus" clearable placeholder="全部" style="width: 140px">
            <el-option label="启用" value="ENABLED" />
            <el-option label="停用" value="DISABLED" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="search">查询</el-button>
          <el-button @click="resetFilters">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="table-card" shadow="never">
      <el-table v-loading="loading" :data="jobs" size="small">
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="jobName" label="任务名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="handlerName" label="Handler" min-width="160" show-overflow-tooltip />
        <el-table-column label="Cron" min-width="150">
          <template #default="{ row }">
            <span class="mono">{{ row.cronExpression }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <StatusTag :status="row.jobStatus" />
          </template>
        </el-table-column>
        <el-table-column label="下次触发" min-width="160">
          <template #default="{ row }">{{ formatDateTime(row.nextTriggerTime) }}</template>
        </el-table-column>
        <el-table-column label="超时/重试" width="120">
          <template #default="{ row }">{{ row.timeoutSeconds }}s / {{ row.maxRetry }}次</template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              link
              :type="row.jobStatus === 'ENABLED' ? 'warning' : 'success'"
              @click="toggleJob(row)"
            >
              {{ row.jobStatus === 'ENABLED' ? '停用' : '启用' }}
            </el-button>
            <el-button link type="primary" @click="trigger(row)">立即执行</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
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

    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新增任务' : '编辑任务'"
      width="640px"
      destroy-on-close
    >
      <el-form ref="formRef" :model="form" :rules="rules" label-width="140px">
        <el-form-item label="任务名称" prop="jobName">
          <el-input v-model="form.jobName" maxlength="128" show-word-limit />
        </el-form-item>
        <el-form-item label="Handler 名称" prop="handlerName">
          <el-input v-model="form.handlerName" maxlength="128" placeholder="如 demoSuccessHandler" />
        </el-form-item>
        <el-form-item label="Cron 表达式" prop="cronExpression">
          <el-input
            v-model="form.cronExpression"
            maxlength="128"
            class="mono"
            placeholder="秒 分 时 日 月 周"
          />
        </el-form-item>
        <el-form-item v-if="dialogMode === 'create'" label="初始状态">
          <el-radio-group v-model="form.jobStatus">
            <el-radio value="DISABLED">停用</el-radio>
            <el-radio value="ENABLED">启用</el-radio>
          </el-radio-group>
        </el-form-item>

        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="超时(秒)">
              <el-input-number v-model="form.timeoutSeconds" :min="1" :max="86400" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="最大重试">
              <el-input-number v-model="form.maxRetry" :min="0" :max="20" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="重试间隔(秒)">
              <el-input-number
                v-model="form.retryIntervalSeconds"
                :min="1"
                :max="86400"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="最大间隔(秒)">
              <el-input-number
                v-model="form.maxRetryIntervalSeconds"
                :min="1"
                :max="604800"
                style="width: 100%"
              />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="任务参数">
          <el-input
            v-model="form.jobParamsText"
            type="textarea"
            :rows="4"
            class="mono"
            placeholder='{"key":"value"}'
          />
        </el-form-item>
        <el-form-item label="描述">
          <el-input
            v-model="form.description"
            type="textarea"
            :rows="2"
            maxlength="512"
            show-word-limit
          />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import {
  createJob,
  deleteJob,
  disableJob,
  enableJob,
  pageJobs,
  triggerJob,
  updateJob
} from '../api/job'
import StatusTag from '../components/StatusTag.vue'
import type { Job, JobStatus } from '../types/api'
import { formatDateTime } from '../utils/format'

const loading = ref(false)
const jobs = ref<Job[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const filters = reactive<{ keyword: string; jobStatus: JobStatus | '' }>({
  keyword: '',
  jobStatus: ''
})

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const form = reactive({
  jobName: '',
  handlerName: '',
  cronExpression: '0 */5 * * * *',
  jobStatus: 'DISABLED',
  timeoutSeconds: 60,
  maxRetry: 3,
  retryIntervalSeconds: 30,
  maxRetryIntervalSeconds: 600,
  jobParamsText: '{}',
  description: ''
})

const rules: FormRules = {
  jobName: [{ required: true, message: '请输入任务名称', trigger: 'blur' }],
  handlerName: [{ required: true, message: '请输入 Handler 名称', trigger: 'blur' }],
  cronExpression: [{ required: true, message: '请输入 Cron 表达式', trigger: 'blur' }]
}

/**
 * 加载任务分页；空字符串过滤条件转为 undefined，避免后端收到空参数。
 */
async function load() {
  loading.value = true
  try {
    const result = await pageJobs({
      page: page.value,
      size: size.value,
      keyword: filters.keyword.trim() || undefined,
      jobStatus: filters.jobStatus || undefined
    })
    jobs.value = result.records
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
  filters.keyword = ''
  filters.jobStatus = ''
  page.value = 1
  load()
}

function onSizeChange() {
  page.value = 1
  load()
}

function resetForm() {
  Object.assign(form, {
    jobName: '',
    handlerName: '',
    cronExpression: '0 */5 * * * *',
    jobStatus: 'DISABLED',
    timeoutSeconds: 60,
    maxRetry: 3,
    retryIntervalSeconds: 30,
    maxRetryIntervalSeconds: 600,
    jobParamsText: '{}',
    description: ''
  })
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  resetForm()
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(row: Job) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  Object.assign(form, {
    jobName: row.jobName,
    handlerName: row.handlerName,
    cronExpression: row.cronExpression,
    jobStatus: row.jobStatus,
    timeoutSeconds: row.timeoutSeconds,
    maxRetry: row.maxRetry,
    retryIntervalSeconds: row.retryIntervalSeconds,
    maxRetryIntervalSeconds: row.maxRetryIntervalSeconds,
    jobParamsText: JSON.stringify(row.jobParams ?? {}, null, 2),
    description: row.description ?? ''
  })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function parseJobParams(): Record<string, unknown> | null {
  const text = form.jobParamsText.trim()
  if (!text) {
    return {}
  }
  try {
    const parsed = JSON.parse(text)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      ElMessage.error('任务参数必须是 JSON 对象')
      return null
    }
    return parsed as Record<string, unknown>
  } catch {
    ElMessage.error('任务参数不是合法 JSON')
    return null
  }
}

/**
 * 保存任务：
 * 1. Element Plus 表单校验；
 * 2. 任务参数必须是 JSON 对象；
 * 3. 创建/更新分别调用对应 API，成功后刷新列表。
 */
async function submit() {
  if (!formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  const jobParams = parseJobParams()
  if (jobParams === null) {
    return
  }

  // 与后端 JobUpdateRequest 保持一致；创建时额外带 jobType/jobStatus。
  const payload = {
    jobName: form.jobName.trim(),
    handlerName: form.handlerName.trim(),
    cronExpression: form.cronExpression.trim(),
    jobParams,
    timeoutSeconds: form.timeoutSeconds,
    maxRetry: form.maxRetry,
    retryIntervalSeconds: form.retryIntervalSeconds,
    maxRetryIntervalSeconds: form.maxRetryIntervalSeconds,
    description: form.description
  }

  submitting.value = true
  try {
    if (dialogMode.value === 'create') {
      await createJob({
        ...payload,
        jobType: 'BEAN',
        jobStatus: form.jobStatus as JobStatus
      })
      ElMessage.success('任务已创建')
    } else if (editingId.value !== null) {
      await updateJob(editingId.value, payload)
      ElMessage.success('任务已更新')
    }
    dialogVisible.value = false
    await load()
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    submitting.value = false
  }
}

/**
 * 启用/停用：状态变化由后端 CAS 处理，前端只需二次确认并刷新。
 */
async function toggleJob(row: Job) {
  const enable = row.jobStatus !== 'ENABLED'
  const action = enable ? '启用' : '停用'
  try {
    await ElMessageBox.confirm(`确定${action}任务「${row.jobName}」？`, '提示', {
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    if (enable) {
      await enableJob(row.id)
    } else {
      await disableJob(row.id)
    }
    ElMessage.success(`已${action}`)
    await load()
  } catch {
    // 错误提示由 http 拦截器统一处理
  }
}

/**
 * 立即执行：后端写执行 + Outbox，不直接发 MQ；返回新的 executionId。
 */
async function trigger(row: Job) {
  try {
    await ElMessageBox.confirm(`立即执行任务「${row.jobName}」？`, '提示', {
      type: 'info'
    })
  } catch {
    return
  }
  try {
    const result = await triggerJob(row.id)
    ElMessage.success(`执行已创建：${result.executionId}`)
  } catch {
    // 错误提示由 http 拦截器统一处理
  }
}

/**
 * 逻辑删除任务；若当前页删空则回退一页。
 */
async function remove(row: Job) {
  try {
    await ElMessageBox.confirm(`确定删除任务「${row.jobName}」？`, '警告', {
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await deleteJob(row.id)
    ElMessage.success('任务已删除')
    if (jobs.value.length === 1 && page.value > 1) {
      page.value -= 1
    }
    await load()
  } catch {
    // 错误提示由 http 拦截器统一处理
  }
}

onMounted(load)
</script>

<style scoped>
:deep(.mono textarea),
:deep(.mono input) {
  font-family: 'JetBrains Mono', Consolas, 'Courier New', monospace;
  font-size: 12px;
}
</style>
