import { del, get, post, put } from './http'
import type {
  Job,
  JobCreatePayload,
  JobPageQuery,
  JobUpdatePayload,
  PageResult,
  TriggerResult
} from '../types/api'

export function pageJobs(params: JobPageQuery): Promise<PageResult<Job>> {
  return get<PageResult<Job>>('/jobs', params)
}

export function getJob(id: number): Promise<Job> {
  return get<Job>(`/jobs/${id}`)
}

export function createJob(payload: JobCreatePayload): Promise<Job> {
  return post<Job>('/jobs', payload)
}

export function updateJob(id: number, payload: JobUpdatePayload): Promise<Job> {
  return put<Job>(`/jobs/${id}`, payload)
}

export function deleteJob(id: number): Promise<void> {
  return del<void>(`/jobs/${id}`)
}

export function enableJob(id: number): Promise<Job> {
  return post<Job>(`/jobs/${id}/enable`)
}

export function disableJob(id: number): Promise<Job> {
  return post<Job>(`/jobs/${id}/disable`)
}

export function triggerJob(id: number): Promise<TriggerResult> {
  return post<TriggerResult>(`/jobs/${id}/trigger`)
}
