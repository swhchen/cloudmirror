package com.cloudmirror.service.rule;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cloudmirror.common.BusinessException;
import com.cloudmirror.common.ErrorCode;
import com.cloudmirror.dto.RuleDtos;
import com.cloudmirror.entity.RuleConfig;
import com.cloudmirror.mapper.RuleConfigMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 规则运行时配置：开关 / 权重 / 级别覆盖 / 阈值参数。
 *
 * <p>设计取舍：
 * <ul>
 *   <li>默认值留在规则类里（代码即文档），表里只存与默认值不同或需要显式存在的行；</li>
 *   <li>启动时把表里没有的规则补一行默认记录，方便前端直接列出全部 13 条；</li>
 *   <li>读走内存缓存，写库后立刻刷新，避免每次校验都查库；</li>
 *   <li>数据库不可用时不阻断启动——退化成「全部默认」，校验照常能跑。</li>
 * </ul>
 */
@Service
public class RuleConfigService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RuleConfigService.class);

    /** 权重上限：允许放大到 5 倍，再大就失去意义了 */
    private static final double MAX_WEIGHT = 5.0;

    private final ObjectProvider<List<ValidateRule>> ruleProvider;
    private final RuleConfigMapper mapper;
    private final ObjectMapper json;
    private final Map<String, RuleSetting> cache = new ConcurrentHashMap<>();

    /** 规则列表懒加载：规则类本身要注入本服务读取阈值，构造期取会形成循环依赖 */
    private volatile List<ValidateRule> rules;

    public RuleConfigService(ObjectProvider<List<ValidateRule>> ruleProvider,
                             RuleConfigMapper mapper,
                             ObjectMapper json) {
        this.ruleProvider = ruleProvider;
        this.mapper = mapper;
        this.json = json;
    }

    /**
     * 启动时补默认行 + 载入缓存。
     *
     * <p>放在 ApplicationRunner 而不是 @PostConstruct：规则 Bean 自己依赖本服务读阈值，
     * 构造期去拿规则列表会形成循环依赖，必须等容器全部装配完再解析。
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            seedMissing();
            reload();
        } catch (RuntimeException e) {
            log.warn("规则配置表不可用，本次按代码默认值运行：{}", e.getMessage());
        }
    }

    /** 规则定义（代码里的默认值） */
    public List<ValidateRule> rules() {
        List<ValidateRule> local = rules;
        if (local == null) {
            synchronized (this) {
                local = rules;
                if (local == null) {
                    local = ruleProvider.getObject().stream()
                            .sorted(Comparator.comparing(ValidateRule::code))
                            .toList();
                    rules = local;
                }
            }
        }
        return local;
    }

    public RuleSetting setting(String code) {
        ValidateRule rule = ruleOf(code);
        RuleSetting fallback = RuleSetting.defaults(rule == null ? Severity.INFO : rule.severity());
        return cache.getOrDefault(code, fallback);
    }

    public double param(String code, String key, double fallback) {
        return setting(code).param(key, fallback);
    }

    public int intParam(String code, String key, int fallback) {
        return setting(code).intParam(key, fallback);
    }

    public long longParam(String code, String key, long fallback) {
        return setting(code).longParam(key, fallback);
    }

    public void reload() {
        List<RuleConfig> rows = mapper.selectList(Wrappers.<RuleConfig>lambdaQuery()
                .orderByAsc(RuleConfig::getRuleCode));
        Map<String, RuleSetting> fresh = new ConcurrentHashMap<>();
        for (RuleConfig row : rows) {
            ValidateRule rule = ruleOf(row.getRuleCode());
            if (rule == null) {
                continue; // 表里有历史规则但代码已删除，忽略
            }
            Severity severity = parseSeverity(row.getSeverityOverride(), rule.severity());
            double weight = row.getWeight() == null ? 1.0 : row.getWeight().doubleValue();
            fresh.put(row.getRuleCode(),
                    new RuleSetting(!Boolean.FALSE.equals(row.getEnabled()), weight, severity, parseParams(row.getParams())));
        }
        cache.clear();
        cache.putAll(fresh);
    }

    public List<RuleDtos.RuleVO> list() {
        List<RuleDtos.RuleVO> result = new ArrayList<>();
        for (ValidateRule rule : rules()) {
            RuleSetting setting = setting(rule.code());
            RuleConfig row = findRow(rule.code());
            result.add(new RuleDtos.RuleVO(
                    rule.code(),
                    rule.name(),
                    rule.severity().name(),
                    setting.enabled(),
                    setting.weight(),
                    setting.severity() == null ? rule.severity().name() : setting.severity().name(),
                    paramsJson(setting.params()),
                    row == null ? null : row.getNote(),
                    row == null ? null : row.getUpdatedAt()));
        }
        return result;
    }

    @Transactional
    public RuleDtos.RuleVO update(String code, RuleDtos.UpdateReq req) {
        ValidateRule rule = ruleOf(code);
        if (rule == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "规则不存在：" + code);
        }
        RuleConfig row = findRow(code);
        if (row == null) {
            row = new RuleConfig();
            row.setRuleCode(code);
            row.setEnabled(true);
            row.setWeight(BigDecimal.ONE);
        }
        if (req.enabled() != null) {
            row.setEnabled(req.enabled());
        }
        if (req.weight() != null) {
            double w = req.weight();
            if (w < 0 || w > MAX_WEIGHT) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "权重必须在 0 ~ " + (int) MAX_WEIGHT + " 之间");
            }
            row.setWeight(BigDecimal.valueOf(w).setScale(2, RoundingMode.HALF_UP));
        }
        if (req.severity() != null) {
            String sev = req.severity().trim().toUpperCase();
            if (!sev.isEmpty() && !List.of("ERROR", "WARN", "INFO").contains(sev)) {
                throw new BusinessException(ErrorCode.BAD_REQUEST, "级别只能是 ERROR / WARN / INFO");
            }
            row.setSeverityOverride(sev.isEmpty() ? null : sev);
        }
        if (req.params() != null) {
            row.setParams(writeParams(req.params()));
        }
        if (req.note() != null) {
            row.setNote(req.note().length() > 200 ? req.note().substring(0, 200) : req.note());
        }
        row.setUpdatedAt(LocalDateTime.now());
        if (row.getId() == null) {
            mapper.insert(row);
        } else {
            mapper.updateById(row);
        }
        reload();
        return list().stream().filter(v -> v.code().equals(code)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "规则不存在：" + code));
    }

    // ---------- 内部 ----------

    private void seedMissing() {
        List<RuleConfig> existing = mapper.selectList(Wrappers.<RuleConfig>lambdaQuery());
        List<String> codes = existing.stream().map(RuleConfig::getRuleCode).toList();
        for (ValidateRule rule : rules()) {
            if (codes.contains(rule.code())) {
                continue;
            }
            RuleConfig row = new RuleConfig();
            row.setRuleCode(rule.code());
            row.setEnabled(true);
            row.setWeight(BigDecimal.ONE);
            row.setParams("{}");
            row.setNote("默认配置：" + rule.name());
            row.setUpdatedAt(LocalDateTime.now());
            mapper.insert(row);
        }
    }

    private RuleConfig findRow(String code) {
        return mapper.selectOne(Wrappers.<RuleConfig>lambdaQuery()
                .eq(RuleConfig::getRuleCode, code)
                .last("limit 1"));
    }

    private ValidateRule ruleOf(String code) {
        return rules().stream().filter(r -> r.code().equals(code)).findFirst().orElse(null);
    }

    private Severity parseSeverity(String raw, Severity fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Severity.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    private Map<String, String> parseParams(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> parsed = json.readValue(raw, new TypeReference<Map<String, Object>>() {});
            Map<String, String> result = new LinkedHashMap<>();
            parsed.forEach((k, v) -> result.put(k, v == null ? "" : String.valueOf(v)));
            return result;
        } catch (Exception e) {
            log.warn("规则参数不是合法 JSON，忽略：{}", raw);
            return Map.of();
        }
    }

    private String paramsJson(Map<String, String> params) {
        try {
            return json.writeValueAsString(params == null ? Map.of() : params);
        } catch (Exception e) {
            return "{}";
        }
    }

    private String writeParams(Map<String, String> params) {
        try {
            return json.writeValueAsString(params);
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.BAD_REQUEST, "参数不是合法 JSON 对象");
        }
    }
}