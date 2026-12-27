import { get } from './http'
import type { Worker } from '../types/api'

export function listWorkers(): Promise<Worker[]> {
  return get<Worker[]>('/workers')
}
