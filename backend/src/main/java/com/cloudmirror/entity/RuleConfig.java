package com.cloudmirror.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 校验规则的运行时配置：开关、计分权重、级别覆盖、阈值参数（JSON）。
 *
 * <p>13 条规则的默认值写死在规则类里，这张表只存「被人改过 / 需要生效」的部分；
 * 表里没有某条规则时按默认值跑，不会因为漏一行数据就少一条规则。
 */
@TableName("asm_rule_config")
public class RuleConfig {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String ruleCode;
    private Boolean enabled;
    private BigDecimal weight;
    /** 覆盖规则自带的级别：ERROR / WARN / INFO；空 = 用规则默认 */
    private String severityOverride;
    /** 阈值参数，JSON 对象，例如 {"tolerance":1.2} */
    private String params;
    private String note;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public void setRuleCode(String ruleCode) {
        this.ruleCode = ruleCode;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public BigDecimal getWeight() {
        return weight;
    }

    public void setWeight(BigDecimal weight) {
        this.weight = weight;
    }

    public String getSeverityOverride() {
        return severityOverride;
    }

    public void setSeverityOverride(String severityOverride) {
        this.severityOverride = severityOverride;
    }

    public String getParams() {
        return params;
    }

    public void setParams(String params) {
        this.params = params;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}