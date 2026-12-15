package com.cloudmirror.service;

import com.cloudmirror.dto.ExperimentDtos;
import com.cloudmirror.service.propagation.PropagationService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批量推演实验接口的行为约束：
 * <ul>
 *   <li>加权模型与朴素跳数基线都要能跑出来；</li>
 *   <li>重试/超时不会改变「跳数」，但会改变「到达时间」与「强度」；</li>
 *   <li>CSV 表头稳定，方便脚本消费。</li>
 * </ul>
 */
class ExperimentServiceTest {

    private final ExperimentService service =
            new ExperimentService(new PropagationService(), null, null);

    /** a → b → c 三级依赖：b 宕机时 c 不受影响，a 受影响 */
    private ExperimentDtos.Request chain(Double retry, Integer timeoutMs) {
        List<ExperimentDtos.NodeIn> nodes = List.of(
                node(1, "a"), node(2, "b"), node(3, "c"));
        List<ExperimentDtos.EdgeIn> edges = List.of(
                edge(11, 1, 2, retry, timeoutMs),
                edge(12, 2, 3, 0.0, 0));
        List<ExperimentDtos.FaultIn> faults = List.of(
                new ExperimentDtos.FaultIn(1L, 2L, "b", "node_down", "high"));
        return new ExperimentDtos.Request(nodes, edges, faults, null, true);
    }

    @Test
    void weightedAndBaselineBothReturned() {
        ExperimentDtos.Response res = service.run(chain(0.0, 0));
        assertEquals(3, res.totalNodes());
        assertEquals(2, res.totalEdges());
        assertEquals(1, res.perFault().size());
        assertEquals(1, res.weighted().affectedCount());
        assertEquals(1, res.baseline().affectedCount());
        assertEquals(0, res.perFault().get(0).delta());
    }

    @Test
    void retryDoesNotChangeHopCountButSpeedsUpArrival() {
        ExperimentDtos.Response plain = service.run(chain(0.0, 200));
        ExperimentDtos.Response retried = service.run(chain(3.0, 200));
        assertEquals(plain.weighted().affectedCount(), retried.weighted().affectedCount());
        long plainArrival = plain.weighted().affected().get(0).arrivalMs();
        long retriedArrival = retried.weighted().affected().get(0).arrivalMs();
        assertEquals(200, plainArrival);
        assertEquals(800, retriedArrival, "超时 200ms × 尝试 4 次 = 800ms");
    }

    @Test
    void csvHasStableHeader() {
        String csv = service.csv(chain(1.0, 100));
        String[] lines = csv.split("\n");
        assertEquals("fault_id,fault_node,weighted_affected,weighted_ratio,baseline_affected,baseline_ratio,delta,top_nodes",
                lines[0]);
        assertTrue(lines.length >= 2);
        assertTrue(lines[1].startsWith("1,b,"));
    }

    private ExperimentDtos.NodeIn node(long id, String name) {
        return new ExperimentDtos.NodeIn(id, name, "container",
                0.0, 1.0, 0, 1024, 0.0, "healthy");
    }

    private ExperimentDtos.EdgeIn edge(long id, long from, long to, Double retry, Integer timeoutMs) {
        return new ExperimentDtos.EdgeIn(id, from, to, "depends_on",
                null, null, true, 1.0, null,
                retry == null ? 0 : retry.intValue(), timeoutMs == null ? 0 : timeoutMs,
                false, false);
    }
}