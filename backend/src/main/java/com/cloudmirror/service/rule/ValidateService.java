package com.cloudmirror.service.rule;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 可运行性校验引擎。
 *
 * <p>纯函数：给定上下文，返回确定结论。不含随机数、不调用模型，同样输入永远同样输出。
 *
 * <p>判定规则：
 * <ul>
 *   <li>存在 ERROR → 不可运行</li>
 *   <li>只有 WARN / INFO → 可运行，但需关注</li>
 *   <li>全部通过 → 可运行</li>
 * </ul>
 * 评分 = 100 - Σ(每条问题的级别分值 × 该规则权重)，下限 0。
 * 级别分值：ERROR 30 / WARN 10 / INFO 2；权重与级别由 {@link RuleConfigService} 提供（默认 1.0、规则自带级别）。
 */
@Service
public class ValidateService {

    private static final int PER_ERROR = 30;
    private static final int PER_WARN = 10;
    private static final int PER_INFO = 2;

    private final List<ValidateRule> rules;
    /** 可为 null：单测直接 new ValidateService(rules) 时按默认配置跑 */
    private final RuleConfigService ruleConfig;

    public ValidateService(List<ValidateRule> rules) {
        this(rules, null);
    }

    @Autowired
    public ValidateService(List<ValidateRule> rules, RuleConfigService ruleConfig) {
        this.rules = rules.stream()
                .sorted(Comparator.comparing(ValidateRule::code))
                .toList();
        this.ruleConfig = ruleConfig;
    }

    public List<ValidateRule> rules() {
        return rules;
    }

    public ValidateResult validate(ValidateContext ctx) {
        if (ctx.nodes().isEmpty()) {
            return new ValidateResult(false, 0, 0, 0, 0,
                    "工程里还没有节点，先装配再校验", List.of(), List.of());
        }
        List<CheckItem> items = new ArrayList<>();
        for (ValidateRule rule : rules) {
            RuleSetting setting = settingOf(rule);
            if (!setting.enabled()) {
                continue;
            }
            for (CheckItem item : rule.check(ctx)) {
                items.add(retag(item, setting));
            }
        }
        items.sort(Comparator
                .comparing(CheckItem::severity)
                .thenComparing(CheckItem::ruleCode));

        int errors = count(items, Severity.ERROR);
        int warns = count(items, Severity.WARN);
        int infos = count(items, Severity.INFO);

        double penalty = 0;
        for (CheckItem item : items) {
            penalty += basePenalty(item.severity()) * weightOf(item.ruleCode());
        }
        int score = Math.max(0, (int) Math.round(100 - penalty));
        boolean runnable = errors == 0;

        List<ValidateResult.RuleStatus> statuses = rules.stream()
                .map(r -> {
                    RuleSetting setting = settingOf(r);
                    int count = (int) items.stream().filter(i -> i.ruleCode().equals(r.code())).count();
                    return new ValidateResult.RuleStatus(r.code(), r.name(), setting.severity(),
                            !setting.enabled() || count == 0, count, setting.enabled());
                })
                .toList();

        return new ValidateResult(runnable, score, errors, warns, infos,
                summary(runnable, errors, warns, infos), items, statuses);
    }

    private RuleSetting settingOf(ValidateRule rule) {
        if (ruleConfig == null) {
            return RuleSetting.defaults(rule.severity());
        }
        return ruleConfig.setting(rule.code());
    }

    private double weightOf(String code) {
        if (ruleConfig == null) {
            return 1.0;
        }
        return ruleConfig.setting(code).weight();
    }

    /** 级别被配置覆盖时，重建一条同内容的 CheckItem */
    private CheckItem retag(CheckItem item, RuleSetting setting) {
        if (setting.severity() == null || setting.severity() == item.severity()) {
            return item;
        }
        return new CheckItem(item.ruleCode(), item.ruleName(), setting.severity(),
                item.message(), item.suggestion(), item.nodeIds(), item.edgeIds());
    }

    private int basePenalty(Severity severity) {
        return switch (severity) {
            case ERROR -> PER_ERROR;
            case WARN -> PER_WARN;
            case INFO -> PER_INFO;
        };
    }

    private int count(List<CheckItem> items, Severity severity) {
        return (int) items.stream().filter(i -> i.severity() == severity).count();
    }

    private String summary(boolean runnable, int errors, int warns, int infos) {
        if (!runnable) {
            return "不可运行：" + errors + " 个错误"
                    + (warns > 0 ? "、" + warns + " 个警告" : "")
                    + (infos > 0 ? "、" + infos + " 个提示" : "");
        }
        if (warns == 0 && infos == 0) {
            return "全部通过，可运行";
        }
        return "可运行，但有 " + warns + " 个警告、" + infos + " 个提示";
    }
}