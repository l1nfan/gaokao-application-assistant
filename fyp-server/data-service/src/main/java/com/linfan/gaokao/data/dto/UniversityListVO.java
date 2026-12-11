package com.linfan.gaokao.data.dto;

import java.math.BigDecimal;

/**
 * 院校列表项（不含简介、学科评估等大字段，减少传输量）。
 */
public class UniversityListVO {

    private Long id;
    private String schoolName;
    private String newSchoolName;
    private Integer rankNo;
    private String province;
    private String city;
    private String schoolType;
    private String affiliation;
    private Integer is985;
    private Integer is211;
    private Integer isDoubleFirst;
    private String ownership;
    private String eduLevel;
    private String gradRate;
    private Integer masterPointCount;
    private Integer doctorPointCount;
    private BigDecimal femaleRatio;
    private BigDecimal maleRatio;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getSchoolName() {
        return schoolName;
    }

    public void setSchoolName(String schoolName) {
        this.schoolName = schoolName;
    }

    public String getNewSchoolName() {
        return newSchoolName;
    }

    public void setNewSchoolName(String newSchoolName) {
        this.newSchoolName = newSchoolName;
    }

    public Integer getRankNo() {
        return rankNo;
    }

    public void setRankNo(Integer rankNo) {
        this.rankNo = rankNo;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getSchoolType() {
        return schoolType;
    }

    public void setSchoolType(String schoolType) {
        this.schoolType = schoolType;
    }

    public String getAffiliation() {
        return affiliation;
    }

    public void setAffiliation(String affiliation) {
        this.affiliation = affiliation;
    }

    public Integer getIs985() {
        return is985;
    }

    public void setIs985(Integer is985) {
        this.is985 = is985;
    }

    public Integer getIs211() {
        return is211;
    }

    public void setIs211(Integer is211) {
        this.is211 = is211;
    }

    public Integer getIsDoubleFirst() {
        return isDoubleFirst;
    }

    public void setIsDoubleFirst(Integer isDoubleFirst) {
        this.isDoubleFirst = isDoubleFirst;
    }

    public String getOwnership() {
        return ownership;
    }

    public void setOwnership(String ownership) {
        this.ownership = ownership;
    }

    public String getEduLevel() {
        return eduLevel;
    }

    public void setEduLevel(String eduLevel) {
        this.eduLevel = eduLevel;
    }

    public String getGradRate() {
        return gradRate;
    }

    public void setGradRate(String gradRate) {
        this.gradRate = gradRate;
    }

    public Integer getMasterPointCount() {
        return masterPointCount;
    }

    public void setMasterPointCount(Integer masterPointCount) {
        this.masterPointCount = masterPointCount;
    }

    public Integer getDoctorPointCount() {
        return doctorPointCount;
    }

    public void setDoctorPointCount(Integer doctorPointCount) {
        this.doctorPointCount = doctorPointCount;
    }

    public BigDecimal getFemaleRatio() {
        return femaleRatio;
    }

    public void setFemaleRatio(BigDecimal femaleRatio) {
        this.femaleRatio = femaleRatio;
    }

    public BigDecimal getMaleRatio() {
        return maleRatio;
    }

    public void setMaleRatio(BigDecimal maleRatio) {
        this.maleRatio = maleRatio;
    }
}
