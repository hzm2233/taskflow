package com.taskflow.admin.service;

import com.taskflow.admin.vo.DlqMessageVO;
import com.taskflow.admin.vo.DlqReplayResultVO;

import java.util.List;

/**
 * 死信队列查看与人工重放。
 */
public interface DlqService {

    /**
     * 查看死信队列消息（不消费消息，ack_requeue_true）。
     *
     * @param limit 单次查看条数，实现层会限制在 1~100
     */
    List<DlqMessageVO> list(int limit);

    /**
     * 取出最早的一条死信并重放到正常交换机。
     * 重放失败会尽力退回死信队列。
     */
    DlqReplayResultVO replayOne();
}
