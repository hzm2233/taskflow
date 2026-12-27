<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">死信队列</h2>
        <div class="page-subtitle">
          查看不会消费消息；重放总是取出最早一条并重新投递到正常交换机
        </div>
      </div>
      <div class="header-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-button
          type="warning"
          :loading="replaying"
          :disabled="messages.length === 0"
          @click="replay"
        >
          重放最早一条
        </el-button>
      </div>
    </div>

    <el-card class="table-card" shadow="never">
      <el-table v-loading="loading" :data="messages" size="small" empty-text="死信队列为空">
        <el-table-column label="消息 ID" min-width="130">
          <template #default="{ row }">
            <span class="mono" :title="row.messageId || ''">{{ shortId(row.messageId) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="执行 ID" min-width="130">
          <template #default="{ row }">
            <span class="mono" :title="row.executionId || ''">{{ shortId(row.executionId) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="jobId" label="任务 ID" width="90" />
        <el-table-column label="任务名称" min-width="150" show-overflow-tooltip>
          <template #default="{ row }">{{ row.jobName || '-' }}</template>
        </el-table-column>
        <el-table-column label="Handler" min-width="160" show-overflow-tooltip>
          <template #default="{ row }">{{ row.handlerName || '-' }}</template>
        </el-table-column>
        <el-table-column label="重试次数" width="90">
          <template #default="{ row }">{{ row.retryCount ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="重新投递" width="100">
          <template #default="{ row }">
            <el-tag :type="row.redelivered ? 'warning' : 'info'" size="small">
              {{ row.redelivered ? '是' : '否' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="路由键" min-width="120">
          <template #default="{ row }">
            <span class="mono">{{ row.routingKey || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPayload(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="payloadDialogVisible" title="死信消息原文" width="760px">
      <pre class="payload-pre">{{ prettyPayload }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { listDlqMessages, replayDlqMessage } from '../api/dlq'
import type { DlqMessage } from '../types/api'
import { shortId } from '../utils/format'

const loading = ref(false)
const replaying = ref(false)
const messages = ref<DlqMessage[]>([])

const payloadDialogVisible = ref(false)
const selectedPayload = ref('')

/**
 * 死信 payload 一般是 JobDispatchMessage 的 JSON 字符串。
 * 解析成功则格式化显示，失败则原样展示，避免页面报错。
 */
const prettyPayload = computed(() => {
  if (!selectedPayload.value) {
    return ''
  }
  try {
    return JSON.stringify(JSON.parse(selectedPayload.value), null, 2)
  } catch {
    return selectedPayload.value
  }
})

async function load() {
  loading.value = true
  try {
    // 只读查看，后端使用 ack_requeue_true，不会把消息移出队列。
    messages.value = await listDlqMessages(50)
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    loading.value = false
  }
}

function openPayload(row: DlqMessage) {
  selectedPayload.value = row.payload || ''
  payloadDialogVisible.value = true
}

async function replay() {
  try {
    await ElMessageBox.confirm(
      '将从死信队列取出最早一条消息并重新投递到正常交换机，确定继续？',
      '提示',
      { type: 'warning' }
    )
  } catch {
    return
  }

  replaying.value = true
  try {
    // 后端会消费一条死信并重新 publish；失败时尽力退回 DLQ。
    const result = await replayDlqMessage()
    ElMessage.success(
      `重放成功：${result.executionId || result.messageId || '消息已重新投递'}`
    )
    await load()
  } catch {
    // 错误提示由 http 拦截器统一处理
  } finally {
    replaying.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.header-actions {
  display: flex;
  gap: 8px;
}

.payload-pre {
  max-height: 60vh;
  margin: 0;
  padding: 12px;
  overflow: auto;
  border-radius: 6px;
  background: #f5f7fa;
  font-family: 'JetBrains Mono', Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
