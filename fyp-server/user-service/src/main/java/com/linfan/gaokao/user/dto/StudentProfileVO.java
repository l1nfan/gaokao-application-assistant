package com.linfan.gaokao.user.dto;

import com.linfan.gaokao.user.entity.StudentProfile;

/**
 * 考生档案视图对象。
 */
public class StudentProfileVO {

    private String realName;
    private String province;
    private Integer examYear;
    private String category;
    private String subjectChoice;
    private Integer score;
    private Integer rankNo;
    private String targetBatch;
    private String inviteCode;
    private String preferredProvinces;
    private String preferredMajors;
    private String preferredCities;
    private Integer maxTuition;
    private String preferenceNote;

    public static StudentProfileVO from(StudentProfile p) {
        if (p == null) {
            return null;
        }
        StudentProfileVO vo = new StudentProfileVO();
        vo.realName = p.getRealName();
        vo.province = p.getProvince();
        vo.examYear = p.getExamYear();
        vo.category = p.getCategory();
        vo.subjectChoice = p.getSubjectChoice();
        vo.score = p.getScore();
        vo.rankNo = p.getRankNo();
        vo.targetBatch = p.getTargetBatch();
        vo.inviteCode = p.getInviteCode();
        vo.preferredProvinces = p.getPreferredProvinces();
        vo.preferredMajors = p.getPreferredMajors();
        vo.preferredCities = p.getPreferredCities();
        vo.maxTuition = p.getMaxTuition();
        vo.preferenceNote = p.getPreferenceNote();
        return vo;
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
}
