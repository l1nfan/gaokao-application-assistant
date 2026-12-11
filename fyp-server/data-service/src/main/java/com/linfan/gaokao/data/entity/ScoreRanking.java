package com.linfan.gaokao.data.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 一分一段/批次控制线（对应表 score_ranking）。
 */
@TableName("score_ranking")
public class ScoreRanking {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Integer examYear;
    private String category;
    private String batch;
    private Integer controlLine;
    private String score;
    private Integer scoreValue;
    private Integer segmentCount;
    private Integer cumulativeCount;
    private String rankRange;
    private String historicalScore;
    private String province;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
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

    public String getBatch() {
        return batch;
    }

    public void setBatch(String batch) {
        this.batch = batch;
    }

    public Integer getControlLine() {
        return controlLine;
    }

    public void setControlLine(Integer controlLine) {
        this.controlLine = controlLine;
    }

    public String getScore() {
        return score;
    }

    public void setScore(String score) {
        this.score = score;
    }

    public Integer getScoreValue() {
        return scoreValue;
    }

    public void setScoreValue(Integer scoreValue) {
        this.scoreValue = scoreValue;
    }

    public Integer getSegmentCount() {
        return segmentCount;
    }

    public void setSegmentCount(Integer segmentCount) {
        this.segmentCount = segmentCount;
    }

    public Integer getCumulativeCount() {
        return cumulativeCount;
    }

    public void setCumulativeCount(Integer cumulativeCount) {
        this.cumulativeCount = cumulativeCount;
    }

    public String getRankRange() {
        return rankRange;
    }

    public void setRankRange(String rankRange) {
        this.rankRange = rankRange;
    }

    public String getHistoricalScore() {
        return historicalScore;
    }

    public void setHistoricalScore(String historicalScore) {
        this.historicalScore = historicalScore;
    }

    public String getProvince() {
        return province;
    }

    public void setProvince(String province) {
        this.province = province;
    }
}
