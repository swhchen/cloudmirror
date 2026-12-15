package com.cloudmirror.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** 节点、端口、画布坐标相关 DTO（入口层就挡住非法数值，规则引擎只负责结构语义） */
public final class NodeDtos {

    /** 画布坐标允许范围：±100 万像素，足够无限画布使用又不会溢出 */
    public static final double POS_LIMIT = 1_000_000d;

    private NodeDtos() {
    }

    public record PortReq(@Min(value = 1, message = "端口号必须 ≥ 1")
                          @Max(value = 65535, message = "端口号必须 ≤ 65535") Integer port,
                          @Size(max = 10) String protocol,
                          @Size(max = 20) String scope,
                          @Min(value = 1, message = "宿主端口必须 ≥ 1")
                          @Max(value = 65535, message = "宿主端口必须 ≤ 65535") Integer hostPort,
                          @Size(max = 100) String purpose) {
    }

    public record PortVO(Long id,
                         Integer port,
                         String protocol,
                         String scope,
                         Integer hostPort,
                         String purpose) {
    }

    public record SaveReq(@NotBlank(message = "节点名不能为空") @Size(max = 100) String name,
                          @NotBlank(message = "节点类型不能为空") String nodeKind,
                          Long modelId,
                          @DecimalMin(value = "0", message = "CPU 核数不能为负")
                          @DecimalMax(value = "1024", message = "CPU 核数过大") BigDecimal cpuCores,
                          @DecimalMin(value = "0", message = "请求核数不能为负")
                          @DecimalMax(value = "1024", message = "请求核数过大") BigDecimal cpuRequest,
                          @Min(value = 0, message = "内存不能为负")
                          @Max(value = 4_194_304, message = "内存过大") Integer memTotalMb,
                          @Min(value = 0, message = "请求内存不能为负")
                          @Max(value = 4_194_304, message = "请求内存过大") Integer memRequestMb,
                          @DecimalMin(value = "0", message = "磁盘不能为负")
                          @DecimalMax(value = "1048576", message = "磁盘过大") BigDecimal diskGb,
                          @Min(value = 1, message = "副本数至少为 1")
                          @Max(value = 1000, message = "副本数过大") Integer replicas,
                          @Size(max = 45) String ip,
                          @Size(max = 100) String runtime,
                          @Size(max = 20) String status,
                          // 坐标范围在 Service 层校验（@DecimalMin 不适合 Double 的对称区间）
                          Double posX,
                          Double posY,
                          @Size(max = 500) String description,
                          @Size(max = 50, message = "单个节点最多 50 个端口") List<PortReq> ports) {
    }

    public record VO(Long id,
                     Long projectId,
                     String name,
                     String nodeKind,
                     Long modelId,
                     String modelName,
                     BigDecimal cpuCores,
                     BigDecimal cpuRequest,
                     Integer memTotalMb,
                     Integer memRequestMb,
                     BigDecimal diskGb,
                     Integer replicas,
                     String ip,
                     String runtime,
                     String status,
                     Double posX,
                     Double posY,
                     String description,
                     List<PortVO> ports) {
    }

    public record Position(Long id, Double x, Double y) {
    }

    public record PositionsReq(@NotEmpty(message = "坐标列表不能为空")
                               @Size(max = 2000, message = "单次最多保存 2000 个坐标") List<Position> positions) {
    }
}