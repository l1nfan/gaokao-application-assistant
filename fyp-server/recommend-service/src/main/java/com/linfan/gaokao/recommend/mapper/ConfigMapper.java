package com.linfan.gaokao.recommend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 系统参数读取（sys_config）：推荐/概率模型权重、阈值、默认数量与缓存时间。
 */
@Mapper
public interface ConfigMapper {

    @Select("SELECT config_key AS configKey, config_value AS configValue FROM sys_config")
    List<Map<String, Object>> selectAll();
}
