package com.taskflow.admin.controller;

import com.taskflow.admin.service.DlqService;
import com.taskflow.admin.vo.DlqMessageVO;
import com.taskflow.admin.vo.DlqReplayResultVO;
import com.taskflow.common.api.R;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 死信队列管理 API。
 */
@Validated // 开启 limit 参数校验
@RestController
@RequestMapping("/api/dlq") // 统一前缀
@RequiredArgsConstructor
public class DlqController {

    /** 死信队列管理服务。 */
    private final DlqService dlqService;

    /**
     * 查看死信消息，不消费队列。
     */
    @GetMapping
    public R<List<DlqMessageVO>> list(
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) { // 单次最多 100 条
        // 以 ack_requeue_true 方式读取，消息仍留在队列
        return R.ok(dlqService.list(limit));
    }

    /**
     * 人工重放最早的一条死信。
     */
    @PostMapping("/replay")
    public R<DlqReplayResultVO> replay() {
        // 取出并确认一条死信，再重新发布到正常交换机
        return R.ok(dlqService.replayOne());
    }
}
