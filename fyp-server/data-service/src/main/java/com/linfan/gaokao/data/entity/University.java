package com.linfan.gaokao.data.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 院校基础信息（对应表 university）。
 */
@TableName("university")
public class University {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String schoolName;
    private String newSchoolName;
    private Integer rankNo;
    private String province;
    private String city;
    private String schoolType;
    private String affiliation;
    /** 驼峰自动映射无法处理 is985 → is_985（数字前不插入下划线），需显式指定列名 */
    @TableField("is_985")
    private Integer is985;
    @TableField("is_211")
    private Integer is211;
    private String topUniClass;
    private Integer isArt;
    private String keyLevel;
    private String ownership;
    private String eduLevel;
    private String gradRate;
    private String nationalSpecialMajor;
    private String provincialSpecialMajor;
    private Integer isNationalKey;
    private String worldClass;
    private Integer isDoubleFirst;
    private Integer masterPointCount;
    private Integer doctorPointCount;
    private String foundedYear;
    private java.math.BigDecimal femaleRatio;
    private java.math.BigDecimal maleRatio;
    private String phone;
    private String email;
    private String address;
    private String website;
    private String disciplineEval;
    private String intro;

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

    public String getTopUniClass() {
        return topUniClass;
    }

    public void setTopUniClass(String topUniClass) {
        this.topUniClass = topUniClass;
    }

    public Integer getIsArt() {
        return isArt;
    }

    public void setIsArt(Integer isArt) {
        this.isArt = isArt;
    }

    public String getKeyLevel() {
        return keyLevel;
    }

    public void setKeyLevel(String keyLevel) {
        this.keyLevel = keyLevel;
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

    public String getNationalSpecialMajor() {
        return nationalSpecialMajor;
    }

    public void setNationalSpecialMajor(String nationalSpecialMajor) {
        this.nationalSpecialMajor = nationalSpecialMajor;
    }

    public String getProvincialSpecialMajor() {
        return provincialSpecialMajor;
    }

    public void setProvincialSpecialMajor(String provincialSpecialMajor) {
        this.provincialSpecialMajor = provincialSpecialMajor;
    }

    public Integer getIsNationalKey() {
        return isNationalKey;
    }

    public void setIsNationalKey(Integer isNationalKey) {
        this.isNationalKey = isNationalKey;
    }

    public String getWorldClass() {
        return worldClass;
    }

    public void setWorldClass(String worldClass) {
        this.worldClass = worldClass;
    }

    public Integer getIsDoubleFirst() {
        return isDoubleFirst;
    }

    public void setIsDoubleFirst(Integer isDoubleFirst) {
        this.isDoubleFirst = isDoubleFirst;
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

    public String getFoundedYear() {
        return foundedYear;
    }

    public void setFoundedYear(String foundedYear) {
        this.foundedYear = foundedYear;
    }

    public java.math.BigDecimal getFemaleRatio() {
        return femaleRatio;
    }

    public void setFemaleRatio(java.math.BigDecimal femaleRatio) {
        this.femaleRatio = femaleRatio;
    }

    public java.math.BigDecimal getMaleRatio() {
        return maleRatio;
    }

    public void setMaleRatio(java.math.BigDecimal maleRatio) {
        this.maleRatio = maleRatio;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public String getWebsite() {
        return website;
    }

    public void setWebsite(String website) {
        this.website = website;
    }

    public String getDisciplineEval() {
        return disciplineEval;
    }

    public void setDisciplineEval(String disciplineEval) {
        this.disciplineEval = disciplineEval;
    }

    public String getIntro() {
        return intro;
    }

    public void setIntro(String intro) {
        this.intro = intro;
    }
}
