package com.cloudmirror.service.propagation;

import com.cloudmirror.service.rule.ValidationModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 重试风暴 / 超时 / 熔断 / 降级 对传播结果的影响。
 *
 * <p>拓扑统一为：订单服务(1) --depends_on--> MySQL(2)，只改边上的失效语义参数。
 */
class RetryStormPropagationTest {

    private final PropagationService service = new PropagationService();

    private List<ValidationModel.Node> nodes() {
        return List.of(
                new ValidationModel.Node(1L, "订单服务", ValidationModel.SERVICE, 0, 1, 0, 2048, 0, "healthy"),
                new ValidationModel.Node(2L, "MySQL", ValidationModel.MIDDLEWARE, 0, 2, 0, 4096, 0, "healthy"));
    }

    private ValidationModel.Edge edge(double weight, int retry, int timeoutMs,
                                      boolean circuitOpen, boolean degradable) {
        return new ValidationModel.Edge(10L, 1L, 2L, ValidationModel.DEPENDS_ON, 100L, 200L,
                true, weight, null, null, retry, timeoutMs, circuitOpen, degradable);
    }

    private ValidationModel.Edge edge(int retry, int timeoutMs, boolean circuitOpen, boolean degradable) {
        return edge(1.0, retry, timeoutMs, circuitOpen, degradable);
    }

    private PropagationResult run(ValidationModel.Edge edge) {
        List<Fault> faults = List.of(new Fault(99L, 2L, "MySQL", "node_down", "critical"));
        return service.propagate(nodes(), List.of(edge), faults);
    }

    @Test
    @DisplayName("重试次数越多，传播强度越高（重试风暴放大）")
    void retryShouldAmplifyStrength() {
        // 用 0.5 的边权，避免强度提前撞到 1.0 上限导致看不出差异
        double noRetry = run(edge(0.5, 0, 1000, false, false)).affectedNodes().get(0).pathStrength();
        double threeRetry = run(edge(0.5, 3, 1000, false, false)).affectedNodes().get(0).pathStrength();

        assertTrue(threeRetry > noRetry,
                "3 次重试的传播强度应高于 0 次重试，实际 " + threeRetry + " vs " + noRetry);
        // 0.5 × (1 + 0.15×3) = 0.725
        assertEquals(0.725, threeRetry, 1e-9);
    }

    @Test
    @DisplayName("配了超时：到达耗时 = 超时 × 尝试次数")
    void timeoutShouldDriveArrivalTime() {
        PropagationResult result = run(edge(2, 500, false, false));
        AffectedNode node = result.affectedNodes().get(0);

        // 500ms × (2 + 1) = 1500ms
        assertEquals(1500L, node.arrivalMillis());
    }

    @Test
    @DisplayName("熔断打开：故障不沿该链路传播")
    void circuitOpenShouldBlockPropagation() {
        PropagationResult result = run(edge(3, 1000, true, false));

        assertTrue(result.affectedNodes().isEmpty(), "熔断后不应有受影响节点：" + result.affectedNodes());
        assertEquals(0, result.directCount());
    }

    @Test
    @DisplayName("可降级依赖：传播强度被打折")
    void degradableShouldAttenuate() {
        double normal = run(edge(0, 1000, false, false)).affectedNodes().get(0).pathStrength();
        double degraded = run(edge(0, 1000, false, true)).affectedNodes().get(0).pathStrength();

        assertTrue(degraded < normal, "可降级应低于普通链路：" + degraded + " vs " + normal);
        // 默认吸收系数 0.7
        assertEquals(0.7, degraded, 1e-9);
    }

    @Test
    @DisplayName("重试 + 可降级同时存在时，结果仍然确定（同输入同输出）")
    void deterministic() {
        PropagationResult a = run(edge(4, 300, false, true));
        PropagationResult b = run(edge(4, 300, false, true));

        assertEquals(a.affectedNodes().get(0).pathStrength(), b.affectedNodes().get(0).pathStrength());
        assertEquals(a.affectedNodes().get(0).arrivalMillis(), b.affectedNodes().get(0).arrivalMillis());
        assertFalse(a.affectedNodes().isEmpty());
    }
}