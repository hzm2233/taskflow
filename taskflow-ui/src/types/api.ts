export interface ApiResponse<T> {
  code: number
  message: string
  data: T
}

export interface PageResult<T> {
  total: number
  page: number
  size: number
  records: T[]
}

export type JobStatus = 'ENABLED' | 'DISABLED'
export type TriggerType = 'CRON' | 'MANUAL' | 'MANUAL_RETRY'
export type ExecutionStatus =
  | 'WAITING'
  | 'DISPATCHED'
  | 'RUNNING'
  | 'WAITING_RETRY'
  | 'SUCCESS'
  | 'FAILED'
  | 'TIMEOUT'
export type WorkerStatus = 'ONLINE' | 'OFFLINE'

export interface Job {
  id: number
  jobName: string
  jobGroup: string
  handlerName: string
  jobType: string
  cronExpression: string
  jobParams: Record<string, unknown>
  jobStatus: JobStatus
  timeoutSeconds: number
  maxRetry: number
  retryIntervalSeconds: number
  maxRetryIntervalSeconds: number
  nextTriggerTime: string | null
  description: string | null
  version: number
  createTime: string
  updateTime: string
}

export interface JobCreatePayload {
  jobName: string
  handlerName: string
  cronExpression: string
  jobType?: 'BEAN'
  jobParams?: Record<string, unknown>
  jobStatus?: JobStatus
  timeoutSeconds: number
  maxRetry: number
  retryIntervalSeconds: number
  maxRetryIntervalSeconds: number
  description?: string
}

export interface JobUpdatePayload {
  jobName: string
  handlerName: string
  cronExpression: string
  jobParams?: Record<string, unknown>
  timeoutSeconds: number
  maxRetry: number
  retryIntervalSeconds: number
  maxRetryIntervalSeconds: number
  description?: string
}

export interface JobPageQuery {
  page: number
  size: number
  keyword?: string
  jobStatus?: JobStatus | ''
}

export interface Execution {
  id: number
  executionId: string
  jobId: number
  jobGroup: string
  jobName: string
  handlerName: string
  triggerType: TriggerType
  parentExecutionId: string | null
  workerId: string | null
  executeStatus: ExecutionStatus
  retryCount: number
  maxRetry: number
  timeoutSeconds: number
  scheduledTime: string | null
  startTime: string | null
  endTime: string | null
  deadlineTime: string | null
  nextRetryTime: string | null
  durationMs: number | null
  errorMessage: string | null
  createTime: string
  updateTime: string
}

export interface ExecutionLog {
  id: number
  executionId: string
  jobId: number
  workerId: string | null
  attemptNo: number
  logType: string
  logLevel: string
  logContent: string
  createTime: string
}

export interface ExecutionPageQuery {
  page: number
  size: number
  jobId?: number
  jobGroup?: string
  executionId?: string
  executeStatus?: ExecutionStatus | ''
  startTime?: string
  endTime?: string
}

export interface Worker {
  workerId: string
  workerIp: string
  workerPort: number
  workerStatus: WorkerStatus
  lastHeartbeatTime: string | null
  registerTime: string
}

export interface TriggerResult {
  executionId: string
  jobId: number
  triggerType: TriggerType
  scheduledTime: string
  executeStatus: ExecutionStatus
}

export interface DashboardOverview {
  totalJobs: number
  enabledJobs: number
  todaySuccess: number
  todayFailed: number
  todayTimeout: number
  runningExecutions: number
  waitingRetryExecutions: number
  pendingOutbox: number
  onlineWorkers: number
  totalWorkers: number
  recentExecutions: Execution[]
}

export interface TrendPoint {
  date: string
  success: number
  failed: number
  timeout: number
}

export interface DlqMessage {
  messageId: string | null
  executionId: string | null
  jobId: number | null
  jobName: string | null
  handlerName: string | null
  retryCount: number | null
  redelivered: boolean
  exchange: string | null
  routingKey: string | null
  payload: string | null
  headers: Record<string, unknown>
}

export interface DlqReplayResult {
  messageId: string | null
  executionId: string | null
  replayed: boolean
  message: string | null
}
