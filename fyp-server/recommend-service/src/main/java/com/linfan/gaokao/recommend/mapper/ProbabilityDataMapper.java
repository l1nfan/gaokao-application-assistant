package com.linfan.gaokao.recommend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 概率内核数据访问（只读）：一分一段、批次控制线、录取数据。
 *
 * 历史录取按“年份 × 院校 × 专业”聚合，取该专业当年最容易录取的一条
 * （min_rank 最大 / min_score 最低）作为该专业的年度录取门槛。
 *
 * 科类参数使用 List&lt;String&gt;：新高考改革过渡省份（物理类↔理科、历史类↔文科）
 * 可在一次查询中同时匹配新旧科类，避免 2022~2024 年历史数据缺失。
 */
@Mapper
public interface ProbabilityDataMapper {

    /**
     * 分数 -> 位次：取 score_value <= 分数 的最高分数段。
     */
    @Select("SELECT cumulative_count AS rankNo, score, score_value AS scoreValue, "
            + "       rank_range AS rankRange, batch, control_line AS controlLine "
            + "FROM score_ranking "
            + "WHERE province = #{province} AND exam_year = #{examYear} AND category = #{category} "
            + "  AND score_value IS NOT NULL AND score_value <= #{score} "
            + "ORDER BY score_value DESC LIMIT 1")
    Map<String, Object> selectScoreToRank(@Param("province") String province,
                                          @Param("examYear") Integer examYear,
                                          @Param("category") String category,
                                          @Param("score") int score);

    /**
     * 位次 -> 分数段：取 cumulative_count >= 位次 的最小累计人数，同一累计人数取分数最高的一条。
     */
    @Select("SELECT cumulative_count AS rankNo, score, score_value AS scoreValue, "
            + "       rank_range AS rankRange, batch, control_line AS controlLine "
            + "FROM score_ranking "
            + "WHERE province = #{province} AND exam_year = #{examYear} AND category = #{category} "
            + "  AND cumulative_count IS NOT NULL AND cumulative_count >= #{rank} "
            + "ORDER BY cumulative_count ASC, score_value DESC LIMIT 1")
    Map<String, Object> selectRankToScore(@Param("province") String province,
                                          @Param("examYear") Integer examYear,
                                          @Param("category") String category,
                                          @Param("rank") long rank);

    /**
     * 某年一分一段整表（回测时在内存中做位次↔分数换算，避免逐条查询）。
     */
    @Select("<script>"
            + "SELECT score_value AS scoreValue, cumulative_count AS cumulativeCount "
            + "FROM score_ranking "
            + "WHERE province = #{province} AND exam_year = #{examYear} "
            + "  AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach> "
            + "  AND score_value IS NOT NULL AND cumulative_count IS NOT NULL "
            + "ORDER BY score_value DESC"
            + "</script>")
    List<Map<String, Object>> selectRankingRows(@Param("province") String province,
                                                @Param("categories") List<String> categories,
                                                @Param("examYear") Integer examYear);

    /**
     * 指定年份（目标年）的批次控制线。
     */
    @Select("SELECT MAX(control_line) FROM score_ranking "
            + "WHERE province = #{province} AND exam_year = #{examYear} AND category = #{category} "
            + "  AND batch = #{batch} AND control_line IS NOT NULL")
    Integer selectControlLine(@Param("province") String province,
                              @Param("examYear") Integer examYear,
                              @Param("category") String category,
                              @Param("batch") String batch);

    /**
     * 批量控制线：按 年份 + 批次 分组（科类可传新旧科类别名）。
     */
    @Select("<script>"
            + "SELECT exam_year AS examYear, batch, MAX(control_line) AS controlLine "
            + "FROM score_ranking "
            + "WHERE province = #{province} "
            + "  AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach> "
            + "  AND control_line IS NOT NULL "
            + "  <if test='fromYear != null'>AND exam_year &gt;= #{fromYear}</if>"
            + "  <if test='toYear != null'>AND exam_year &lt;= #{toYear}</if>"
            + "GROUP BY exam_year, batch"
            + "</script>")
    List<Map<String, Object>> selectControlLines(@Param("province") String province,
                                                 @Param("categories") List<String> categories,
                                                 @Param("fromYear") Integer fromYear,
                                                 @Param("toYear") Integer toYear);

    /**
     * 单个院校专业的历史录取门槛（每年一条，取最容易录取的一条）。
     */
    @Select("<script>"
            + "SELECT examYear, category, batch, minScore, minRank FROM ("
            + "  SELECT exam_year AS examYear, category, batch, min_score AS minScore, min_rank AS minRank, "
            + "         ROW_NUMBER() OVER (PARTITION BY exam_year ORDER BY min_rank DESC, min_score ASC) rn "
            + "  FROM major_admission_score "
            + "  WHERE province = #{province} "
            + "    AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach> "
            + "    AND school_name = #{schoolName} AND major_name = #{majorName} "
            + "    AND exam_year BETWEEN #{fromYear} AND #{toYear} "
            + "    AND min_rank IS NOT NULL AND min_score IS NOT NULL"
            + ") t WHERE rn = 1 ORDER BY examYear"
            + "</script>")
    List<Map<String, Object>> selectTargetHistory(@Param("province") String province,
                                                  @Param("categories") List<String> categories,
                                                  @Param("schoolName") String schoolName,
                                                  @Param("majorName") String majorName,
                                                  @Param("fromYear") int fromYear,
                                                  @Param("toYear") int toYear);

    /**
     * 某省份/年份/科类在录取数据中是否有记录（用于推荐失败时提示可用科类）。
     */
    @Select("SELECT DISTINCT category FROM major_admission_score "
            + "WHERE province = #{province} AND exam_year = #{examYear} AND min_rank IS NOT NULL "
            + "ORDER BY category")
    List<String> selectCategories(@Param("province") String province,
                                  @Param("examYear") Integer examYear);

    /**
     * 某省份是否存在该科类的录取数据（用于判断“旧科类映射”是否适用于该省）。
     * 注意：只判断科类是否存在于数据中，不要求 min_rank 非空（西藏等省份位次为空但科类存在）。
     */
    @Select("SELECT COUNT(*) FROM major_admission_score "
            + "WHERE province = #{province} AND category = #{category}")
    int countCategory(@Param("province") String province,
                      @Param("category") String category);

    /**
     * 某省份/年份是否有指定科类的一分一段数据（用于西藏等无数据省份的友好提示）。
     */
    @Select("<script>"
            + "SELECT COUNT(*) FROM score_ranking "
            + "WHERE province = #{province} AND exam_year = #{examYear} "
            + "  AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach>"
            + "</script>")
    int countRanking(@Param("province") String province,
                     @Param("examYear") Integer examYear,
                     @Param("categories") List<String> categories);

    /**
     * 某年份全部院校专业的录取门槛（回测用，每个院校专业取最容易录取的一条）。
     */
    @Select("<script>"
            + "SELECT schoolName, majorName, examYear, batch, minScore, minRank FROM ("
            + "  SELECT school_name AS schoolName, major_name AS majorName, exam_year AS examYear, batch, "
            + "         min_score AS minScore, min_rank AS minRank, "
            + "         ROW_NUMBER() OVER (PARTITION BY school_name, major_name ORDER BY min_rank DESC, min_score ASC) rn "
            + "  FROM major_admission_score "
            + "  WHERE province = #{province} "
            + "    AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach> "
            + "    AND exam_year = #{examYear} "
            + "    AND min_rank IS NOT NULL AND min_score IS NOT NULL"
            + ") t WHERE rn = 1"
            + "</script>")
    List<Map<String, Object>> selectYearCutoffs(@Param("province") String province,
                                                @Param("categories") List<String> categories,
                                                @Param("examYear") int examYear);

    /**
     * 某年份全部院校专业的录取门槛（推荐用，额外带回院校地区/985/211/备注/选科要求，供偏好过滤）。
     */
    @Select("<script>"
            + "SELECT schoolName, majorName, examYear, category, batch, minScore, minRank, schoolProvince, "
            + "       is985, is211, majorNote, subjectRequirement FROM ("
            + "  SELECT school_name AS schoolName, major_name AS majorName, exam_year AS examYear, "
            + "         category, batch, min_score AS minScore, min_rank AS minRank, "
            + "         school_province AS schoolProvince, is_985 AS is985, is_211 AS is211, "
            + "         major_note AS majorNote, subject_requirement AS subjectRequirement, "
            + "         ROW_NUMBER() OVER (PARTITION BY school_name, major_name ORDER BY min_rank DESC, min_score ASC) rn "
            + "  FROM major_admission_score "
            + "  WHERE province = #{province} "
            + "    AND category IN <foreach collection='categories' item='cat' open='(' separator=',' close=')'>#{cat}</foreach> "
            + "    AND exam_year = #{examYear} "
            + "    AND min_rank IS NOT NULL AND min_score IS NOT NULL"
            + ") t WHERE rn = 1"
            + "</script>")
    List<Map<String, Object>> selectYearTargets(@Param("province") String province,
                                                @Param("categories") List<String> categories,
                                                @Param("examYear") int examYear);
}
