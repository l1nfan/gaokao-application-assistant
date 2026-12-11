package com.linfan.gaokao.recommend.service;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.CategoryMapping;
import com.linfan.gaokao.recommend.dto.ProbabilityRequest;
import com.linfan.gaokao.recommend.mapper.ProbabilityDataMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 录取概率评估服务（模块7）。
 *
 * 流程：考生分数/位次 → 目标院校专业近三年录取门槛 → 位次法 + 线差法 → 综合概率 + 冲稳保分档。
 */
@Service
public class ProbabilityService {

    private final ProbabilityDataMapper dataMapper;
    private final RankConverter rankConverter;
    private final LineDiffCalculator lineDiffCalculator;
    private final ModelConfigService modelConfigService;

    public ProbabilityService(ProbabilityDataMapper dataMapper, RankConverter rankConverter,
                              LineDiffCalculator lineDiffCalculator, ModelConfigService modelConfigService) {
        this.dataMapper = dataMapper;
        this.rankConverter = rankConverter;
        this.lineDiffCalculator = lineDiffCalculator;
        this.modelConfigService = modelConfigService;
    }

    /**
     * 单个院校专业的录取概率评估。
     */
    public Map<String, Object> evaluate(ProbabilityRequest request) {
        if (request == null) {
            throw new BizException("请求参数不能为空");
        }
        String province = requireText(request.getProvince(), "请选择考生省份");
        String category = requireText(request.getCategory(), "请选择科类");
        if (request.getExamYear() == null) {
            throw new BizException("请选择高考年份");
        }
        String schoolName = requireText(request.getSchoolName(), "请选择目标院校");
        String majorName = requireText(request.getMajorName(), "请选择目标专业");
        int examYear = request.getExamYear();
        // 该省不存在该科类时直接给出可用科类提示，避免误用旧科类别名
        if (dataMapper.countCategory(province, category) == 0) {
            List<String> available = dataMapper.selectCategories(province, examYear);
            String hint = (available == null || available.isEmpty()) ? ""
                    : "；可用科类：" + String.join("、", available);
            throw new BizException("该省份没有「" + category + "」科类的录取数据" + hint);
        }

        // 1. 考生位次/分数
        Integer candidateRank = request.getRank();
        Integer candidateScore = request.getScore();
        if (candidateRank == null && candidateScore == null) {
            throw new BizException("请提供考生分数或位次");
        }
        if (candidateRank == null) {
            candidateRank = rankConverter.rankByScore(province, examYear, category, candidateScore);
            if (candidateRank == null) {
                throw new BizException("未找到该分数在 " + examYear + " 年的一分一段数据，请检查省份/科类/分数"
                        + "（西藏等少数省份暂未提供一分一段表，暂无法评估）");
            }
        }
        if (candidateScore == null) {
            candidateScore = rankConverter.scoreValueByRank(province, examYear, category, candidateRank);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("province", province);
        result.put("category", category);
        result.put("examYear", examYear);
        result.put("schoolName", schoolName);
        result.put("majorName", majorName);
        result.put("candidateRank", candidateRank);
        result.put("candidateScore", candidateScore);

        // 2. 近三年历史录取门槛（目标年之前 1~3 年）；改革过渡省份合并新旧科类
        int fromYear = examYear - 3;
        int toYear = examYear - 1;
        List<String> historyCategories = CategoryMapping.withAliases(category);        List<Map<String, Object>> history = TargetAggregator.aggregateHistoryRows(
                dataMapper.selectTargetHistory(province, historyCategories, schoolName, majorName,
                        fromYear, toYear),
                modelConfigService.settings().aggregateStrategy());
        if (history.isEmpty()) {
            result.put("available", false);
            result.put("reason", "该院校专业在 " + fromYear + "~" + toYear + " 年没有可用的录取数据，暂无法评估");
            return result;
        }
        boolean mappedHistory = history.stream()
                .anyMatch(row -> row.get("category") != null && !category.equals(String.valueOf(row.get("category"))));
        String mappingNote = mappedHistory ? CategoryMapping.mappingNote(category) : null;

        List<Double> rankValues = new ArrayList<>();
        List<Integer> rankYears = new ArrayList<>();
        List<Double> lineDiffValues = new ArrayList<>();
        List<Integer> lineDiffYears = new ArrayList<>();
        List<Map<String, Object>> historyDetail = new ArrayList<>();
        Map<String, Integer> controlLines = lineDiffCalculator.controlLineMap(
                province, category, fromYear - 1, examYear);

        String latestBatch = null;
        int latestYear = 0;
        Integer latestRank = null;
        Integer latestLineDiff = null;
        int latestLineDiffYear = 0;
        for (Map<String, Object> row : history) {
            Integer year = rankConverter.toInt(row.get("examYear"));
            Integer minRank = rankConverter.toInt(row.get("minRank"));
            Integer minScore = rankConverter.toInt(row.get("minScore"));
            String batch = row.get("batch") == null ? null : String.valueOf(row.get("batch"));
            if (year == null || minRank == null) {
                continue;
            }
            rankYears.add(year);
            rankValues.add(minRank.doubleValue());
            Integer controlLine = lineDiffCalculator.find(controlLines, year, batch);
            Integer diff = (controlLine == null || minScore == null) ? null : minScore - controlLine;
            if (diff != null) {
                lineDiffValues.add(diff.doubleValue());
                lineDiffYears.add(year);
                if (year > latestLineDiffYear) {
                    latestLineDiffYear = year;
                    latestLineDiff = diff;
                }
            }
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("examYear", year);
            detail.put("batch", batch);
            detail.put("minScore", minScore);
            detail.put("minRank", minRank);
            detail.put("controlLine", controlLine);
            detail.put("lineDiff", diff);
            historyDetail.add(detail);
            if (year > latestYear) {
                latestYear = year;
                latestBatch = batch;
                latestRank = minRank;
            }
        }
        if (rankValues.isEmpty() || latestRank == null) {
            result.put("available", false);
            result.put("reason", "历史录取位次数据不足，暂无法评估");
            return result;
        }
        result.put("history", historyDetail);
        result.put("batch", latestBatch);

        // 3. 位次法：以最近一年录取门槛位次为基准（回测表明该基准优于加权均值/线性外推），
        //    历史波动率作为正态分布标准差。
        ProbabilityModel.WeightedStats rankStats = ProbabilityModel.weightedStats(rankValues, rankYears, examYear);
        double sigmaRank = ProbabilityModel.sigmaRankFloor(rankStats, 0.05, 50.0);
        double predictedRank = latestRank;
        double pRank = ProbabilityModel.rankProbability(candidateRank, predictedRank, sigmaRank);

        // 4. 线差法：以最近一年线差为基准，加上目标年批次线得到预测门槛分。
        Double pLine = null;
        Integer predictedLineDiff = null;
        Integer predictedCutoffScore = null;
        Double sigmaScore = null;
        if (!lineDiffValues.isEmpty() && latestBatch != null && latestLineDiff != null) {
            ProbabilityModel.WeightedStats diffStats =
                    ProbabilityModel.weightedStats(lineDiffValues, lineDiffYears, examYear);
            Integer targetControlLine = lineDiffCalculator.find(controlLines, examYear, latestBatch);
            if (targetControlLine == null) {
                // 目标年份控制线尚未公布（如预测未来年份）时，用最近一年控制线近似
                targetControlLine = lineDiffCalculator.find(controlLines, latestYear, latestBatch);
            }
            if (targetControlLine != null) {
                predictedLineDiff = latestLineDiff;
                predictedCutoffScore = targetControlLine + predictedLineDiff;
                sigmaScore = ProbabilityModel.sigmaScoreFloor(diffStats, 6.0);
                if (candidateScore != null) {
                    pLine = ProbabilityModel.scoreProbability(candidateScore, predictedCutoffScore, sigmaScore);
                }
            }
        }

        double probability;
        ModelConfigService.Settings settings = modelConfigService.settings();
        probability = ProbabilityModel.combine(pRank, pLine, settings.weightRank(), settings.weightLine());
        result.put("available", true);
        result.put("probability", round3(probability));
        result.put("probabilityPercent", Math.round(probability * 1000) / 10.0);
        result.put("bucket", ProbabilityModel.bucket(probability, settings.thresholdBao(), settings.thresholdWen()));
        result.put("pRank", round3(pRank));
        result.put("pLine", pLine == null ? null : round3(pLine));
        result.put("predictedRank", Math.round(predictedRank));
        result.put("predictedRankSource", latestYear);
        result.put("rankSigma", Math.round(sigmaRank));
        result.put("predictedLineDiff", predictedLineDiff);
        result.put("predictedCutoffScore", predictedCutoffScore);
        result.put("scoreSigma", sigmaScore == null ? null : Math.round(sigmaScore * 10) / 10.0);
        result.put("rankSamples", rankStats.getN());
        result.put("model", "位次法(基准=最近一年门槛,权重" + settings.weightRank()
                + ") + 线差法(基准=最近一年线差,权重" + settings.weightLine() + ")");
        if (mappingNote != null) {
            result.put("historyMappingNote", mappingNote);
        }
        result.put("note", "概率基于近三年录取波动与正态近似，仅供参考");
        return result;
    }

    private double round3(double v) {
        return Math.round(v * 1000) / 1000.0;
    }

    private String requireText(String value, String message) {
        if (!StringUtils.hasText(value)) {
            throw new BizException(message);
        }
        return value.trim();
    }
}
