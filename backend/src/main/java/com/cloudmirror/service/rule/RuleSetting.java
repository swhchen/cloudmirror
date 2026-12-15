package com.cloudmirror.service.rule;

import java.util.Map;

/**
 * 一条规则生效后的设置（缓存里的不可变快照）。
 *
 * @param enabled   开关：关掉后这条规则不参与校验、也不参与计分
 * @param weight    计分权重：0.5 = 这条规则只扣一半分，2 = 加倍扣分
 * @param severity  级别覆盖，null 表示用规则自带的级别
 * @param params    阈值参数，键值都是字符串，取值时用 param(key, default)
 */
public record RuleSetting(boolean enabled, double weight, Severity severity, Map<String, String> params) {

    public static RuleSetting defaults(Severity severity) {
        return new RuleSetting(true, 1.0, severity, Map.of());
    }

    public double param(String key, double fallback) {
        String raw = params.get(key);
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public int intParam(String key, int fallback) {
        return (int) Math.round(param(key, fallback));
    }

    public long longParam(String key, long fallback) {
        return Math.round(param(key, fallback));
    }
}