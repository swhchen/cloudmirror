package com.cloudmirror.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.cloudmirror.entity.RuleConfig;
import org.apache.ibatis.annotations.Mapper;

/** 规则运行时配置 */
@Mapper
public interface RuleConfigMapper extends BaseMapper<RuleConfig> {
}