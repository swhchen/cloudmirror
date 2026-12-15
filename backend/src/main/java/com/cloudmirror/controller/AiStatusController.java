package com.cloudmirror.controller;

import com.cloudmirror.common.Result;
import com.cloudmirror.service.AiService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI 服务状态：前端用它显示「模型诊断 / 规则诊断」。
 */
@RestController
@RequestMapping("/api/ai")
public class AiStatusController {

    private final AiService aiService;

    public AiStatusController(AiService aiService) {
        this.aiService = aiService;
    }

    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        return Result.ok(aiService.health());
    }
}