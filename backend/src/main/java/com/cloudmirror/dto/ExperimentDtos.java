package com.cloudmirror.dto;

import jakarta.validation.constraints.NotNull;

import java.util.List;

/**
 * 批量推演实验接口的出入参。
 *
 * <p>用途：把「改代码里写死的拓扑 → 跑一次 → 截图」变成「喂 JSON → 拿结构化结果 → 出 CSV」，
 * 这样才可能跑 30 个拓扑 × 多算法的对比实验。
 */
public final class ExperimentDtos {

    private ExperimentDtos() {
    }

    public record Request(@NotNull(message = "nodes 不能为空") List<NodeIn> nodes,
                          @NotNull(message = "edges 不能为空") List<EdgeIn> edges,
                          @NotNull(message = "faults 不能为空") List<FaultIn> faults,
                          Integer windowSeconds,
                          Boolean includeBaseline) {
    }

    public record NodeIn(Long id,
                         String name,
                         String kind,
                         Double cpuCores,
                         Double cpuRequest,
                         Integer memTotalMb,
                         Integer memRequestMb,
                         Double diskGb,
                         String status) {
    }

    public record EdgeIn(Long id,
                         Long sourceNodeId,
                         Long targetNodeId,
                         String kind,
                         Long sourcePortId,
                         Long targetPortId,
                         Boolean strong,
                         Double weight,
                         Integer latencyMs,
                         Integer retryCount,
                         Integer timeoutMs,
                         Boolean circuitOpen,
                         Boolean degradable) {
    }

    public record FaultIn(Long id,
                          Long nodeId,
                          String nodeName,
                          String type,
                          String severity) {
    }

    /** 单个受影响节点的输出 */
    public record AffectedOut(long nodeId,
                              String nodeName,
                              int distance,
                              String impactLevel,
                              String impactClass,
                              double strength,
                              double dependencyRatio,
                              long arrivalMs,
                              List<String> path) {
    }

    /** 一次推演的汇总 */
    public record Combined(int affectedCount,
                           double impactRatio,
                           int directCount,
                           int indirectCount,
                           int certainCount,
                           List<AffectedOut> affected) {
    }

    /**
     * 单故障对比行：加权模型 vs 朴素跳数基线。
     *
     * @param delta 影响节点数之差（正数代表加权模型认为波及更多）
     */
    public record FaultRow(long faultId,
                           long faultNodeId,
                           String faultNodeName,
                           int weightedAffected,
                           double weightedRatio,
                           int baselineAffected,
                           double baselineRatio,
                           int delta,
                           List<AffectedOut> top) {
    }

    public record Response(int totalNodes,
                           int totalEdges,
                           int faultCount,
                           Combined weighted,
                           Combined baseline,
                           List<FaultRow> perFault,
                           String summary) {
    }
}