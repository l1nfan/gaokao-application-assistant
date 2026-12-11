package com.linfan.gaokao.user.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 考生档案表 student_profile。
 */
@TableName("student_profile")
public class StudentProfile {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String realName;
    /** 高考省份，如"河南" */
    private String province;
    private Integer examYear;
    /** 科类：物理类 / 历史类 / 综合 / 理科 / 文科 */
    private String category;
    /** 选考科目，如"物理+化学+生物" */
    private String subjectChoice;
    private Integer score;
    private Integer rankNo;
    private String targetBatch;
    /** 家长绑定邀请码 */
    private String inviteCode;
    /* ===== 家庭偏好问卷（模块2.2/2.8） ===== */
    /** 意向省份，逗号分隔，如"广东,江苏" */
    private String preferredProvinces;
    /** 意向专业关键字，逗号分隔，如"计算机,电子信息" */
    private String preferredMajors;
    /** 意向城市，逗号分隔 */
    private String preferredCities;
    /** 可接受学费上限（元/年） */
    private Integer maxTuition;
    /** 偏好备注 */
    private String preferenceNote;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public String getRealName() {
        return realName;
    }

    public void setRealName(String realName) {
        this.realName = realName;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public Integer getExamYear() {
        return examYear;
    }

    public void setExamYear(Integer examYear) {
        this.examYear = examYear;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSubjectChoice() {
        return subjectChoice;
    }

    public void setSubjectChoice(String subjectChoice) {
        this.subjectChoice = subjectChoice;
    }

    public Integer getScore() {
        return score;
    }

    public void setScore(Integer score) {
        this.score = score;
    }

    public Integer getRankNo() {
        return rankNo;
    }

    public void setRankNo(Integer rankNo) {
        this.rankNo = rankNo;
    }

    public String getTargetBatch() {
        return targetBatch;
    }

    public void setTargetBatch(String targetBatch) {
        this.targetBatch = targetBatch;
    }

    public String getInviteCode() {
        return inviteCode;
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    public String getPreferredProvinces() {
        return preferredProvinces;
    }

    public void setPreferredProvinces(String preferredProvinces) {
        this.preferredProvinces = preferredProvinces;
    }

    public String getPreferredMajors() {
        return preferredMajors;
    }

    public void setPreferredMajors(String preferredMajors) {
        this.preferredMajors = preferredMajors;
    }

    public String getPreferredCities() {
        return preferredCities;
    }

    public void setPreferredCities(String preferredCities) {
        this.preferredCities = preferredCities;
    }

    public Integer getMaxTuition() {
        return maxTuition;
    }

    public void setMaxTuition(Integer maxTuition) {
        this.maxTuition = maxTuition;
    }

    public String getPreferenceNote() {
        return preferenceNote;
    }

    public void setPreferenceNote(String preferenceNote) {
        this.preferenceNote = preferenceNote;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
