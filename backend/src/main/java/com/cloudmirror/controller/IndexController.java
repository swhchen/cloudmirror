package com.cloudmirror.controller;

import com.cloudmirror.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 接口索引：根路径 / 交给前端页面，接口清单放在 /api 与 /api/info。
 */
@RestController
public class IndexController {

    @GetMapping({"/api", "/api/info"})
    public Result<Map<String, String>> index() {
        Map<String, String> links = new LinkedHashMap<>();
        links.put("app", "云镜推演（CloudMirror Deduction）");
        links.put("ui", "/");
        links.put("health", "/api/health");
        links.put("swagger", "/swagger-ui.html");
        links.put("apiDocs", "/v3/api-docs");
        return Result.ok(links);
    }
}
