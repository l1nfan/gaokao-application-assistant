package com.linfan.gaokao.recommend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Map;

/**
 * 考生档案只读访问（模块8 推荐时读取分数/位次/科类/选科）。
 *
 * 档案由 user-service 维护，recommend-service 只读同一数据库中的 student_profile。
 */
@Mapper
public interface ProfileDataMapper {

    @Select("SELECT user_id AS userId, province, exam_year AS examYear, category, "
            + "       subject_choice AS subjectChoice, score, rank_no AS rankNo, target_batch AS targetBatch, "
            + "       preferred_provinces AS preferredProvinces, preferred_majors AS preferredMajors, "
            + "       preferred_cities AS preferredCities, max_tuition AS maxTuition, "
            + "       preference_note AS preferenceNote "
            + "FROM student_profile WHERE user_id = #{userId}")
    Map<String, Object> selectByUserId(@Param("userId") Long userId);
}
