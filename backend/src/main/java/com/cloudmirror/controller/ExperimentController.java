package com.cloudmirror.controller;

import com.cloudmirror.common.Result;
import com.cloudmirror.dto.ExperimentDtos;
import com.cloudmirror.service.ExperimentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 批量推演实验接口。
 *
 * <p>给对比实验用的：喂拓扑 JSON，拿「加权模型 vs 朴素跳数」的结果矩阵。
 */
@RestController
@RequestMapping("/api")
public class ExperimentController {

    private final ExperimentService experimentService;

    public ExperimentController(ExperimentService experimentService) {
        this.experimentService = experimentService;
    }

    @PostMapping("/experiments/propagate")
    public Result<ExperimentDtos.Response> propagate(@Valid @RequestBody ExperimentDtos.Request req) {
        return Result.ok(experimentService.run(req));
    }

    @PostMapping("/experiments/propagate/csv")
    public ResponseEntity<byte[]> csv(@Valid @RequestBody ExperimentDtos.Request req) {
        return csvResponse("experiment-matrix.csv", experimentService.csv(req));
    }

    /** 用库里的工程：每个节点单独注入宕机，跑全量矩阵 */
    @GetMapping("/projects/{projectId}/experiments/csv")
    public ResponseEntity<byte[]> projectCsv(@PathVariable Long projectId) {
        return csvResponse("project-" + projectId + "-matrix.csv", experimentService.projectCsv(projectId));
    }

    private ResponseEntity<byte[]> csvResponse(String filename, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(bytes);
    }
}