package com.cloudmirror.controller;

import com.cloudmirror.service.ReportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 一键导出分析报告。
 *
 * <p>返回自包含 HTML：直接浏览器打开 → Ctrl+P → 存为 PDF，就是一份可归档的实验报告。
 */
@RestController
@RequestMapping("/api/projects/{projectId}/report")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping(produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> html(@PathVariable Long projectId) {
        byte[] body = reportService.html(projectId).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body(body);
    }

    @GetMapping(value = "/download", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<byte[]> download(@PathVariable Long projectId) {
        byte[] body = reportService.html(projectId).getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"cloudmirror-report-" + projectId + ".html\"")
                .contentType(new MediaType("text", "html", StandardCharsets.UTF_8))
                .body(body);
    }
}