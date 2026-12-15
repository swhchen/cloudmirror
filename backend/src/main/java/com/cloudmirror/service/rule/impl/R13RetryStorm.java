package com.cloudmirror.service.rule.impl;

import com.cloudmirror.service.rule.CheckItem;
import com.cloudmirror.service.rule.Severity;
import com.cloudmirror.service.rule.ValidateContext;
import com.cloudmirror.service.rule.ValidateRule;
import com.cloudmirror.service.rule.ValidationModel;
import com.cloudmirror.service.rule.RuleConfigService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * R13 重试风暴风险。
 *
 * <p>云原生故障里最常见的放大器就是「重试」：下游一慢，调用方重试，压力翻倍，
 * 于是下游更慢。这里在装配期就把风险点标出来：
 * <ul>
 *   <li>重试次数 ≥ 阈值（默认 3，可由规则配置调整）→ 警告：故障时会把下游压力放大数倍</li>
 *   <li>超时 × 尝试次数 &gt; 阈值（默认 5 秒）→ 提示：一次失败就要占住调用线程，容易拖垮线程池</li>
 * </ul>
 *
 * <p>同时给出「可降级 / 已熔断」的正向提示，方便对比。
 */
@Component
public class R13RetryStorm implements ValidateRule {

    private static final int RETRY_WARN_THRESHOLD = 3;
    private static final long TOTAL_WAIT_WARN_MS = 5_000L;

    private final RuleConfigService ruleConfig;

    public R13RetryStorm() {
        this(null);
    }

    @Autowired
    public R13RetryStorm(RuleConfigService ruleConfig) {
        this.ruleConfig = ruleConfig;
    }

    @Override
    public String code() {
        return "R13";
    }

    @Override
    public String name() {
        return "重试风暴风险";
    }

    @Override
    public Severity severity() {
        return Severity.WARN;
    }

    @Override
    public List<CheckItem> check(ValidateContext ctx) {
        int retryThreshold = ruleConfig == null
                ? RETRY_WARN_THRESHOLD : ruleConfig.intParam("R13", "retryThreshold", RETRY_WARN_THRESHOLD);
        long totalWaitThreshold = ruleConfig == null
                ? TOTAL_WAIT_WARN_MS : ruleConfig.longParam("R13", "totalWaitMs", TOTAL_WAIT_WARN_MS);
        List<CheckItem> items = new ArrayList<>();
        for (ValidationModel.Edge e : ctx.dependsEdges()) {
            ValidationModel.Node src = ctx.node(e.sourceNodeId());
            ValidationModel.Node tgt = ctx.node(e.targetNodeId());
            if (src == null || tgt == null || e.circuitOpen()) {
                continue; // 已熔断的链路已经不会再打下游，不计入风暴风险
            }
            if (e.retryCount() >= retryThreshold) {
                items.add(CheckItem.of(this,
                        String.format("%s → %s 配置了 %d 次重试：%s 故障时会把请求量放大到约 %d 倍",
                                src.name(), tgt.name(), e.retryCount(), tgt.name(), e.retryCount() + 1),
                        "把重试降到 1–2 次并加退避（指数退避 + 抖动），或给这条依赖配熔断与降级",
                        List.of(src.id(), tgt.id()), List.of(e.id())));
            }
            long totalWait = (long) Math.max(e.timeoutMs(), 0) * (Math.max(e.retryCount(), 0) + 1L);
            if (e.timeoutMs() > 0 && totalWait > totalWaitThreshold) {
                items.add(CheckItem.of(this,
                        String.format("%s → %s 单次失败最坏要等 %d 秒（超时 %d ms × 尝试 %d 次），容易占满线程池",
                                src.name(), tgt.name(), totalWait / 1000, e.timeoutMs(), e.retryCount() + 1),
                        "缩短超时时间或减少重试次数；必须长等待的场景改用异步 + 熔断",
                        List.of(src.id(), tgt.id()), List.of(e.id())));
            }
        }
        return items;
    }
}