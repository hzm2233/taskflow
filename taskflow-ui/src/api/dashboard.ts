import { get } from './http'
import type { DashboardOverview, TrendPoint } from '../types/api'

export function getDashboardOverview(): Promise<DashboardOverview> {
  return get<DashboardOverview>('/dashboard/overview')
}

export function getDashboardTrend(days = 7): Promise<TrendPoint[]> {
  return get<TrendPoint[]>('/dashboard/trend', { days })
}
