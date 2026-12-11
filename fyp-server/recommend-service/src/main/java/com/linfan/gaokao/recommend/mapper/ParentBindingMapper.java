package com.linfan.gaokao.recommend.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 家长-考生绑定关系只读访问（模块9：家长只读查看绑定考生的志愿方案）。
 *
 * 绑定关系由 user-service 维护，recommend-service 只读同一数据库中的 parent_binding / sys_user。
 */
@Mapper
public interface ParentBindingMapper {

    /**
     * 家长已绑定的考生列表。
     */
    @Select("SELECT b.student_user_id AS studentUserId, u.username AS username, b.relation AS relation "
            + "FROM parent_binding b JOIN sys_user u ON u.id = b.student_user_id "
            + "WHERE b.parent_user_id = #{parentUserId} AND b.status = 1 ORDER BY b.id")
    List<Map<String, Object>> selectChildren(@Param("parentUserId") Long parentUserId);

    /**
     * 校验家长与考生的绑定关系是否有效。
     */
    @Select("SELECT COUNT(*) FROM parent_binding "
            + "WHERE parent_user_id = #{parentUserId} AND student_user_id = #{studentUserId} AND status = 1")
    int countBinding(@Param("parentUserId") Long parentUserId,
                     @Param("studentUserId") Long studentUserId);
}
