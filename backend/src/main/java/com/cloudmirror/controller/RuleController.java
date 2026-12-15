package com.cloudmirror.controller;

import com.cloudmirror.common.Result;
import com.cloudmirror.dto.RuleDtos;
import com.cloudmirror.service.rule.RuleConfigService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 校验规则配置：列出 13 条规则的开关/权重/阈值，并支持在线调整 */
@RestController
@RequestMapping("/api/rules")
public class RuleController {

    private final RuleConfigService ruleConfigService;

    public RuleController(RuleConfigService ruleConfigService) {
        this.ruleConfigService = ruleConfigService;
    }

    @GetMapping
    public Result<List<RuleDtos.RuleVO>> list() {
        return Result.ok(ruleConfigService.list());
    }

    @PutMapping("/{code}")
    public Result<RuleDtos.RuleVO> update(@PathVariable String code,
                                          @RequestBody RuleDtos.UpdateReq req) {
        return Result.ok(ruleConfigService.update(code, req));
    }
}