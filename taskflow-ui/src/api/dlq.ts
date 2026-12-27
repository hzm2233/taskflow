import { get, post } from './http'
import type { DlqMessage, DlqReplayResult } from '../types/api'

/**
 * 查看死信消息（ack_requeue_true，不消费）。
 */
export function listDlqMessages(limit = 50): Promise<DlqMessage[]> {
  return get<DlqMessage[]>('/dlq', { limit })
}

/**
 * 重放最早一条死信。后端取出即确认，并重新投递到正常交换机。
 */
export function replayDlqMessage(): Promise<DlqReplayResult> {
  return post<DlqReplayResult>('/dlq/replay')
}
