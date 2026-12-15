package com.cloudmirror.dto;

import java.time.LocalDateTime;
import java.util.Map;

/** 校验规则配置的出入参 */
public final class RuleDtos {

    private RuleDtos() {
    }

    /**
     * @param defaultSeverity 规则代码里写死的级别
     * @param severity        当前生效级别（可能被覆盖）
     * @param params          生效的阈值参数（JSON 字符串）
     */
    public record RuleVO(String code,
                         String name,
                         String defaultSeverity,
                         boolean enabled,
                         double weight,
                         String severity,
                         String params,
                         String note,
                         LocalDateTime updatedAt) {
    }

    /** 全部字段可空：只传要改的项 */
    public record UpdateReq(Boolean enabled,
                            Double weight,
                            String severity,
                            Map<String, String> params,
                            String note) {
    }
}