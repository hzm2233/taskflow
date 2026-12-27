package com.taskflow.admin.controller;

import com.taskflow.admin.service.WorkerService;
import com.taskflow.admin.vo.WorkerVO;
import com.taskflow.common.api.R;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Worker 节点查询 API。
 */
@RestController
@RequestMapping("/api/workers") // 统一前缀
@RequiredArgsConstructor
public class WorkerController {

    /** Worker 节点查询服务。 */
    private final WorkerService workerService;

    /**
     * Worker 节点列表；状态通过 Redis 心跳实时判断。
     */
    @GetMapping
    public R<List<WorkerVO>> list() {
        // 返回 DB 节点信息 + 实时心跳状态
        return R.ok(workerService.list());
    }
}
