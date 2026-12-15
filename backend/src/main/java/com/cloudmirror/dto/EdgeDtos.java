package com.cloudmirror.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * 连线 DTO。
 *
 * <p>除基础链路参数外，新增三个「云原生失效语义」字段，供传播推演使用：
 * <ul>
 *   <li>{@code retryCount} 调用方重试次数：重试风暴会把故障放大</li>
 *   <li>{@code timeoutMs} 调用超时：故障时等待超时，传播耗时按「超时 × 尝试次数」估算</li>
 *   <li>{@code circuitOpen} 熔断是否打开：打开的链路不会继续把故障传下去</li>
 *   <li>{@code degradable} 是否可降级：可降级的依赖把传播强度打折（有兜底逻辑）</li>
 * </ul>
 */
public final class EdgeDtos {

    public static final int MAX_RETRY = 10;
    public static final int MAX_TIMEOUT_MS = 600_000;

    private EdgeDtos() {
    }

    public record SaveReq(@NotBlank(message = "连线类型不能为空") String edgeKind,
                          @NotNull(message = "源节点不能为空") Long sourceNodeId,
                          @NotNull(message = "目标节点不能为空") Long targetNodeId,
                          Long sourcePortId,
                          Long targetPortId,
                          @Min(value = 0, message = "带宽不能为负")
                          @Max(value = 1_000_000, message = "带宽过大") Integer bandwidthMbps,
                          @Min(value = 0, message = "延迟不能为负")
                          @Max(value = MAX_TIMEOUT_MS, message = "延迟过大") Integer latencyMs,
                          Boolean strong,
                          @DecimalMin(value = "0", message = "权重不能为负")
                          @DecimalMax(value = "99.99", message = "权重不能超过 99.99") BigDecimal weight,
                          @Min(value = 0, message = "重试次数不能为负")
                          @Max(value = MAX_RETRY, message = "重试次数不能超过 10") Integer retryCount,
                          @Min(value = 0, message = "超时不能为负")
                          @Max(value = MAX_TIMEOUT_MS, message = "超时过大") Integer timeoutMs,
                          Boolean circuitOpen,
                          Boolean degradable,
                          @Size(max = 300) String description) {
    }

    public record VO(Long id,
                     String edgeKind,
                     Long sourceNodeId,
                     Long targetNodeId,
                     Long sourcePortId,
                     Long targetPortId,
                     Integer bandwidthMbps,
                     Integer latencyMs,
                     Boolean strong,
                     BigDecimal weight,
                     Integer retryCount,
                     Integer timeoutMs,
                     Boolean circuitOpen,
                     Boolean degradable,
                     String description) {
    }
}