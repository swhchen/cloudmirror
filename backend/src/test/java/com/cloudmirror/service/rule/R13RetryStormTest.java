package com.cloudmirror.service.rule;

import com.cloudmirror.service.rule.impl.R13RetryStorm;
import com.cloudmirror.service.rule.ValidationModel.Edge;
import com.cloudmirror.service.rule.ValidationModel.Node;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R13 重试风暴风险 */
class R13RetryStormTest {

    private final R13RetryStorm rule = new R13RetryStorm();

    private ValidateContext ctx(Edge edge) {
        List<Node> nodes = List.of(
                new Node(1L, "订单服务", ValidationModel.SERVICE, 0, 1, 0, 2048, 0, "healthy"),
                new Node(2L, "MySQL", ValidationModel.MIDDLEWARE, 0, 2, 0, 4096, 0, "healthy"));
        List<Edge> edges = new ArrayList<>();
        edges.add(edge);
        return new ValidateContext(nodes, List.of(), edges, List.of());
    }

    private Edge edge(int retry, int timeoutMs, boolean circuitOpen) {
        return new Edge(10L, 1L, 2L, ValidationModel.DEPENDS_ON, 0L, 0L,
                true, 1.0, null, null, retry, timeoutMs, circuitOpen, false);
    }

    @Test
    @DisplayName("规则元信息：编号 R13、级别 WARN")
    void meta() {
        assertEquals("R13", rule.code());
        assertEquals(Severity.WARN, rule.severity());
        assertEquals("重试风暴风险", rule.name());
    }

    @Test
    @DisplayName("重试 5 次 → 报重试风暴")
    void highRetryShouldWarn() {
        List<CheckItem> items = rule.check(ctx(edge(5, 0, false)));
        assertEquals(1, items.size());
        assertTrue(items.get(0).message().contains("5 次重试"));
        assertTrue(items.get(0).message().contains("放大到约 6 倍"));
    }

    @Test
    @DisplayName("超时 2s × 尝试 3 次 = 6s > 5s → 报线程占用风险")
    void longTotalWaitShouldWarn() {
        List<CheckItem> items = rule.check(ctx(edge(2, 2000, false)));
        assertEquals(1, items.size());
        assertTrue(items.get(0).message().contains("6 秒"));
    }

    @Test
    @DisplayName("已熔断的链路不再计风险")
    void circuitOpenShouldBeIgnored() {
        assertTrue(rule.check(ctx(edge(5, 2000, true))).isEmpty());
    }

    @Test
    @DisplayName("默认参数（0 重试、无超时）不报警，避免噪音")
    void defaultEdgeShouldPass() {
        assertTrue(rule.check(ctx(edge(0, 0, false))).isEmpty());
    }
}