/**
 * 后端返回 ISO-8601（2026-12-12T10:00:00），表格展示时转为空格分隔并去掉毫秒。
 */
export function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-'
  }
  return value.replace('T', ' ').slice(0, 19)
}

/**
 * 执行耗时展示：小于 1s 用毫秒，否则用秒（保留两位小数）。
 */
export function formatDuration(ms?: number | null): string {
  if (ms === null || ms === undefined) {
    return '-'
  }
  if (ms < 1000) {
    return `${ms} ms`
  }
  return `${(ms / 1000).toFixed(2)} s`
}

/**
 * UUID 在列表中只展示前 N 位，完整值通过 title 悬浮查看。
 */
export function shortId(value?: string | null, keep = 8): string {
  if (!value) {
    return '-'
  }
  return value.length > keep ? `${value.slice(0, keep)}…` : value
}

/**
 * 通用空值展示。
 */
export function displayValue(value: unknown): string {
  if (value === null || value === undefined || value === '') {
    return '-'
  }
  return String(value)
}
