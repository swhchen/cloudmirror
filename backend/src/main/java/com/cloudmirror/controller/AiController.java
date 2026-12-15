package com.cloudmirror.controller;

import com.cloudmirror.common.Result;
import com.cloudmirror.dto.AiDtos;
import com.cloudmirror.service.AiRunner;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** AI 辅助诊断：调用 Python 服务，失败自动降级；诊断结论全部留痕可回溯 */
@RestController
@RequestMapping("/api/projects/{projectId}/ai")
public class AiController {

    private final AiRunner aiRunner;

    public AiController(AiRunner aiRunner) {
        this.aiRunner = aiRunner;
    }

    @PostMapping("/diagnose")
    public Result<AiDtos.Response> diagnose(@PathVariable Long projectId) {
        return Result.ok(aiRunner.diagnose(projectId));
    }

    /** 诊断历史：看当时用的是模型还是规则、耗时多少、有没有降级 */
    @GetMapping("/diagnoses")
    public Result<List<AiDtos.HistoryItem>> history(@PathVariable Long projectId,
                                                    @RequestParam(defaultValue = "20") int limit) {
        return Result.ok(aiRunner.history(projectId, limit));
    }
}