package com.cloudmirror.dto;

import java.time.LocalDateTime;

/** AI 诊断返回结构 */
public final class AiDtos {

    private AiDtos() {
    }

    /**
     * @param source          llm / fallback / local-fallback
     * @param online          是否真的调用了 Python AI 服务
     * @param analysisId      关联的推演快照（没有推演记录时为 null）
     * @param model           实际模型名（规则兜底为空）
     * @param latencyMs       AI 服务耗时
     * @param degradedReason  降级原因（连不上 / 超时 / 非 200），正常时为空
     * @param createdAt       本条诊断的落库时间
     */
    public record Response(String source, String content, boolean online,
                           Long analysisId, String model, Integer latencyMs,
                           String degradedReason, LocalDateTime createdAt) {
    }

    /** 诊断历史条目 */
    public record HistoryItem(Long id,
                              Long analysisId,
                              String source,
                              String model,
                              Integer latencyMs,
                              String degradedReason,
                              LocalDateTime createdAt,
                              String content) {
    }
}