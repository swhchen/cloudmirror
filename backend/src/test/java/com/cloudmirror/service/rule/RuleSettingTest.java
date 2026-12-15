package com.cloudmirror.service.rule;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 规则配置的取值语义：缺参数走默认、脏数据不炸、权重/级别生效 */
class RuleSettingTest {

    @Test
    void missingParamFallsBack() {
        RuleSetting setting = RuleSetting.defaults(Severity.ERROR);
        assertEquals(1.0, setting.param("tolerance", 1.0));
        assertTrue(setting.enabled());
        assertEquals(1.0, setting.weight());
    }

    @Test
    void parsesNumbers() {
        RuleSetting setting = new RuleSetting(true, 2.0, Severity.WARN,
                Map.of("tolerance", "1.2", "retryThreshold", "2"));
        assertEquals(1.2, setting.param("tolerance", 1.0));
        assertEquals(2, setting.intParam("retryThreshold", 3));
        assertEquals(2.0, setting.weight());
        assertEquals(Severity.WARN, setting.severity());
    }

    @Test
    void dirtyValueFallsBackInsteadOfThrowing() {
        RuleSetting setting = new RuleSetting(false, 1.0, Severity.INFO,
                Map.of("tolerance", "abc"));
        assertEquals(1.0, setting.param("tolerance", 1.0));
        assertFalse(setting.enabled());
    }
}