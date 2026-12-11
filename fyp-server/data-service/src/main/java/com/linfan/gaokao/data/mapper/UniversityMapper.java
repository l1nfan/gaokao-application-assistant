package com.linfan.gaokao.data.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.linfan.gaokao.data.entity.University;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 院校基础信息 Mapper。
 */
@Mapper
public interface UniversityMapper extends BaseMapper<University> {

    /**
     * 院校库中出现的省份（用于筛选器），按院校数倒序。
     */
    @Select("SELECT province AS value, COUNT(*) AS count FROM university "
            + "WHERE province IS NOT NULL AND province <> '' GROUP BY province ORDER BY count DESC")
    List<Map<String, Object>> selectProvinceOptions();

    /**
     * 院校类型选项。
     */
    @Select("SELECT school_type AS value, COUNT(*) AS count FROM university "
            + "WHERE school_type IS NOT NULL AND school_type <> '' GROUP BY school_type ORDER BY count DESC")
    List<Map<String, Object>> selectSchoolTypeOptions();

    /**
     * 办学性质选项。
     */
    @Select("SELECT ownership AS value, COUNT(*) AS count FROM university "
            + "WHERE ownership IS NOT NULL AND ownership <> '' GROUP BY ownership ORDER BY count DESC")
    List<Map<String, Object>> selectOwnershipOptions();

    /**
     * 办学层次选项。
     */
    @Select("SELECT edu_level AS value, COUNT(*) AS count FROM university "
            + "WHERE edu_level IS NOT NULL AND edu_level <> '' GROUP BY edu_level ORDER BY count DESC")
    List<Map<String, Object>> selectEduLevelOptions();

    /**
     * 按院校名称精确查（同时兼容更名后的新名称），供详情页关联录取数据使用。
     */
    @Select("SELECT * FROM university WHERE school_name = #{name} OR new_school_name = #{name} LIMIT 1")
    University selectByName(@Param("name") String name);
}
