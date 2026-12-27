import { get, post } from './http'
import type {
  Execution,
  ExecutionLog,
  ExecutionPageQuery,
  PageResult,
  TriggerResult
} from '../types/api'

export function pageExecutions(
  params: ExecutionPageQuery
): Promise<PageResult<Execution>> {
  return get<PageResult<Execution>>('/executions', params)
}

export function getExecution(executionId: string): Promise<Execution> {
  return get<Execution>(`/executions/${executionId}`)
}

export function getExecutionLogs(
  executionId: string,
  limit = 1000
): Promise<ExecutionLog[]> {
  return get<ExecutionLog[]>(`/executions/${executionId}/logs`, { limit })
}

export function retryExecution(executionId: string): Promise<TriggerResult> {
  return post<TriggerResult>(`/executions/${executionId}/retry`)
}
