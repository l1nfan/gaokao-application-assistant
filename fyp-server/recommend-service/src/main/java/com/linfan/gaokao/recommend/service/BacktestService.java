package com.linfan.gaokao.recommend.service;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.CategoryMapping;
import com.linfan.gaokao.recommend.mapper.ProbabilityDataMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 概率模型回测（模块7 验收与论文实验数据）。
 *
 * <h3>实验设计（无数据泄漏）</h3>
 * <ul>
 *   <li>目标年份为 targetYear（默认 2025），模型只使用 targetYear 之前三年的录取数据（2022~2024）训练；</li>
 *   <li>对每个“院校 + 专业”目标，以最近一年（2024）的实际录取门槛位次为基准，
 *       构造 9 个虚拟考生位次（基准 × 0.7 ~ 1.3），验证模型能否正确区分是否会录取；</li>
 *   <li>真实标签：虚拟考生位次 ≤ targetYear 实际录取门槛位次 → 应被录取；</li>
 *   <li>对比三种方法（位次法 / 线差法 / 综合）在阈值 0.5 下的准确率、精确率、召回率、F1、AUC、Brier，
 *       并给出分档校准表与门槛位次预测误差（MAPE）。</li>
 * </ul>
 * 选择虚拟考生而非真实考生，是因为数据集中没有个人信息；该设计在论文中作为“回测方法”说明。
 */
@Service
public class BacktestService {

    private static final double[] RATIOS = {0.7, 0.8, 0.9, 0.95, 1.0, 1.05, 1.1, 1.2, 1.3};
    private static final String KEY_SEP = "\u0001";

    private final ProbabilityDataMapper dataMapper;
    private final RankConverter rankConverter;
    private final LineDiffCalculator lineDiffCalculator;
    private final ModelConfigService modelConfigService;

    public BacktestService(ProbabilityDataMapper dataMapper, RankConverter rankConverter,
                           LineDiffCalculator lineDiffCalculator, ModelConfigService modelConfigService) {
        this.dataMapper = dataMapper;
        this.rankConverter = rankConverter;
        this.lineDiffCalculator = lineDiffCalculator;
        this.modelConfigService = modelConfigService;
    }

    /**
     * 执行回测。
     *
     * @param targetYear 预测目标年份（如 2025）
     * @param sampleSize 抽样目标数（按院校专业排序后等距抽样），默认 300
     */
    public Map<String, Object> run(String province, String category, Integer targetYear, Integer sampleSize) {
        return run(province, category, targetYear, sampleSize, null);
    }

    /**
     * @param strategy 聚合策略 EASIEST/HARDEST/MEDIAN；为空时读取 sys_config
     */
    public Map<String, Object> run(String province, String category, Integer targetYear,
                                   Integer sampleSize, String strategy) {
        if (!StringUtils.hasText(province)) {
            throw new BizException("请选择考生省份");
        }
        if (!StringUtils.hasText(category)) {
            throw new BizException("请选择科类");
        }
        if (targetYear == null) {
            throw new BizException("请选择目标年份");
        }
        int size = sampleSize == null || sampleSize <= 0 ? 300 : Math.min(sampleSize, 500);
        int fromYear = targetYear - 3;
        int toYear = targetYear - 1;
        ModelConfigService.Settings settings = modelConfigService.settings();
        String aggregateStrategy = TargetAggregator.normalize(
                strategy != null ? strategy : settings.aggregateStrategy());
        List<String> historyCategories = CategoryMapping.withAliases(category);

        // 1. 加载历史门槛：key = 院校 + 专业，value = 年份 -> 聚合后记录
        Map<String, Map<Integer, Map<String, Object>>> history = new HashMap<>();
        for (int year = fromYear; year <= toYear; year++) {
            List<Map<String, Object>> yearRows = TargetAggregator.aggregateYearRows(
                    dataMapper.selectYearCutoffs(province, historyCategories, year), aggregateStrategy);
            for (Map<String, Object> row : yearRows) {
                String key = key(row.get("schoolName"), row.get("majorName"));
                history.computeIfAbsent(key, k -> new HashMap<>()).put(year, row);
            }
        }

        // 2. 目标年实际门槛：对“是否至少有一个专业组可录”口径，标签始终取最容易录取
        List<Map<String, Object>> actualRows = TargetAggregator.aggregateYearRows(
                dataMapper.selectYearCutoffs(province, List.of(category), targetYear),
                TargetAggregator.EASIEST);
        Map<String, Map<String, Object>> actual = new HashMap<>();
        for (Map<String, Object> row : actualRows) {
            actual.put(key(row.get("schoolName"), row.get("majorName")), row);
        }
        List<String> candidates = new ArrayList<>();
        for (String key : actual.keySet()) {
            Map<Integer, Map<String, Object>> h = history.get(key);
            if (h != null && h.size() >= 2) {
                candidates.add(key);
            }
        }
        Collections.sort(candidates);
        if (candidates.isEmpty()) {
            throw new BizException("目标年份没有足够的历史数据可用于回测（需要至少 2 年历史录取）");
        }
        int stride = Math.max(1, candidates.size() / size);
        List<String> sampled = new ArrayList<>();
        for (int i = 0; i < candidates.size() && sampled.size() < size; i += stride) {
            sampled.add(candidates.get(i));
        }

        // 3. 目标年份一分一段（位次 -> 分数换算）
        List<Map<String, Object>> rankingRows = dataMapper.selectRankingRows(
                province, List.of(category), targetYear);
        int[] scoreValues = new int[rankingRows.size()];
        long[] cumulative = new long[rankingRows.size()];
        for (int i = 0; i < rankingRows.size(); i++) {
            scoreValues[i] = rankConverter.toInt(rankingRows.get(i).get("scoreValue")) == null
                    ? 0 : rankConverter.toInt(rankingRows.get(i).get("scoreValue"));
            Long c = toLong(rankingRows.get(i).get("cumulativeCount"));
            cumulative[i] = c == null ? 0 : c;
        }

        // 4. 控制线
        Map<String, Integer> controlLines = lineDiffCalculator.controlLineMap(
                province, category, fromYear, targetYear);

        List<Double> pRankList = new ArrayList<>();
        List<Double> pLineList = new ArrayList<>();
        List<Boolean> pLineLabels = new ArrayList<>();
        List<Double> pCombinedList = new ArrayList<>();
        List<Boolean> labels = new ArrayList<>();
        List<Boolean> baselinePreds = new ArrayList<>();
        double cutoffApeSum = 0;
        int cutoffApeN = 0;

        for (String key : sampled) {
            Map<Integer, Map<String, Object>> h = history.get(key);
            Map<String, Object> actualRow = actual.get(key);
            long actualRank = toLong(actualRow.get("minRank")) == null ? 0 : toLong(actualRow.get("minRank"));

            List<Double> rankValues = new ArrayList<>();
            List<Integer> rankYears = new ArrayList<>();
            List<Double> diffValues = new ArrayList<>();
            List<Integer> diffYears = new ArrayList<>();
            int latestYear = 0;
            String latestBatch = null;
            for (Integer year : new ArrayList<>(h.keySet())) {
                Map<String, Object> row = h.get(year);
                Integer minRank = rankConverter.toInt(row.get("minRank"));
                Integer minScore = rankConverter.toInt(row.get("minScore"));
                String batch = row.get("batch") == null ? null : String.valueOf(row.get("batch"));
                if (minRank == null) {
                    continue;
                }
                rankValues.add(minRank.doubleValue());
                rankYears.add(year);
                Integer controlLine = lineDiffCalculator.find(controlLines, year, batch);
                if (controlLine != null && minScore != null) {
                    diffValues.add((double) (minScore - controlLine));
                    diffYears.add(year);
                }
                if (year > latestYear) {
                    latestYear = year;
                    latestBatch = batch;
                }
            }
            if (rankValues.size() < 2) {
                continue;
            }
            Map<String, Object> latestRow = h.get(latestYear);
            long baseRank = latestRow == null || toLong(latestRow.get("minRank")) == null
                    ? 0 : toLong(latestRow.get("minRank"));
            if (baseRank <= 0) {
                continue;
            }
            // 位次法：以最近一年门槛位次为基准，历史波动率作为正态分布标准差
            ProbabilityModel.WeightedStats rankStats =
                    ProbabilityModel.weightedStats(rankValues, rankYears, targetYear);
            double sigmaRank = ProbabilityModel.sigmaRankFloor(rankStats, 0.05, 50.0);
            double predictedRank = baseRank;

            // 线差法：以最近一年线差为基准 + 目标年批次线
            Double predictedCutoff = null;
            double sigmaScore = 0;
            int latestDiffYear = 0;
            Integer latestDiff = null;
            for (int i = 0; i < diffYears.size(); i++) {
                if (diffYears.get(i) > latestDiffYear) {
                    latestDiffYear = diffYears.get(i);
                    latestDiff = (int) Math.round(diffValues.get(i));
                }
            }
            if (latestDiff != null && latestBatch != null) {
                ProbabilityModel.WeightedStats diffStats =
                        ProbabilityModel.weightedStats(diffValues, diffYears, targetYear);
                Integer targetControlLine = lineDiffCalculator.find(controlLines, targetYear, latestBatch);
                if (targetControlLine == null) {
                    targetControlLine = lineDiffCalculator.find(controlLines, latestDiffYear, latestBatch);
                }
                if (targetControlLine != null) {
                    predictedCutoff = (double) (targetControlLine + latestDiff);
                    sigmaScore = ProbabilityModel.sigmaScoreFloor(diffStats, 6.0);
                }
            }

            for (double ratio : RATIOS) {
                long candidateRank = Math.round(baseRank * ratio);
                boolean label = candidateRank <= actualRank;

                double pRank = ProbabilityModel.rankProbability(candidateRank, predictedRank, sigmaRank);
                Double pLine = null;
                if (predictedCutoff != null) {
                    Integer candidateScore = scoreForRank(scoreValues, cumulative, candidateRank);
                    if (candidateScore != null) {
                        pLine = ProbabilityModel.scoreProbability(candidateScore, predictedCutoff, sigmaScore);
                    }
                }
                pRankList.add(pRank);
                pCombinedList.add(ProbabilityModel.combine(
                        pRank, pLine, settings.weightRank(), settings.weightLine()));
                if (pLine != null) {
                    pLineList.add(pLine);
                    pLineLabels.add(label);
                }
                labels.add(label);
                baselinePreds.add(candidateRank <= baseRank);
            }
            cutoffApeSum += Math.abs(predictedRank - actualRank) / Math.max(1.0, actualRank);
            cutoffApeN++;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("province", province);
        result.put("category", category);
        result.put("targetYear", targetYear);
        result.put("historyYears", fromYear + "~" + toYear);
        result.put("totalTargetsWithHistory", candidates.size());
        result.put("sampledTargets", sampled.size());
        result.put("candidatesPerTarget", RATIOS.length);
        result.put("totalPredictions", labels.size());
        result.put("cutoffMape", cutoffApeN == 0 ? null : Math.round(cutoffApeSum / cutoffApeN * 10000) / 10000.0);
        result.put("aggregationStrategy", aggregateStrategy);

        // 5. 指标
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("rank", evaluate(pRankList, labels));
        metrics.put("lineDiff", evaluate(pLineList, pLineLabels));
        metrics.put("combined", evaluate(pCombinedList, labels));
        metrics.put("baselineLastYear", evaluateBoolean(baselinePreds, labels));
        result.put("metrics", metrics);
        result.put("config", config(settings));
        result.put("note", "虚拟考生以最近一年实际门槛位次为基准构造；模型仅使用目标年之前三年数据，无数据泄漏");
        return result;
    }

    /**
     * 某年份各方法在阈值 0.5 下的分类指标。
     */
    private Map<String, Object> evaluate(List<Double> probabilities, List<Boolean> labels) {
        int n = probabilities.size();
        Map<String, Object> metrics = new LinkedHashMap<>();
        if (n == 0) {
            metrics.put("size", 0);
            return metrics;
        }
        int tp = 0, fp = 0, tn = 0, fn = 0;
        double brier = 0;
        for (int i = 0; i < n; i++) {
            double p = probabilities.get(i);
            boolean pred = p >= 0.5;
            boolean label = Boolean.TRUE.equals(labels.get(i));
            if (pred && label) {
                tp++;
            } else if (pred) {
                fp++;
            } else if (label) {
                fn++;
            } else {
                tn++;
            }
            brier += Math.pow(p - (label ? 1 : 0), 2);
        }
        double accuracy = (double) (tp + tn) / n;
        double precision = tp + fp == 0 ? 0 : (double) tp / (tp + fp);
        double recall = tp + fn == 0 ? 0 : (double) tp / (tp + fn);
        double f1 = precision + recall == 0 ? 0 : 2 * precision * recall / (precision + recall);
        metrics.put("size", n);
        metrics.put("tp", tp);
        metrics.put("fp", fp);
        metrics.put("tn", tn);
        metrics.put("fn", fn);
        metrics.put("accuracy", round4(accuracy));
        metrics.put("precision", round4(precision));
        metrics.put("recall", round4(recall));
        metrics.put("f1", round4(f1));
        metrics.put("auc", round4(auc(probabilities, labels)));
        metrics.put("brier", round4(brier / n));
        metrics.put("calibration", calibration(probabilities, labels));
        metrics.put("buckets", bucketAnalysis(probabilities, labels));
        return metrics;
    }

    /**
     * 冲/稳/保分档的实际录取率（检验概率分档的业务含义）。
     */
    private List<Map<String, Object>> bucketAnalysis(List<Double> probabilities, List<Boolean> labels) {
        String[] order = {"冲", "稳", "保"};
        Map<String, int[]> stats = new LinkedHashMap<>();
        Map<String, Double> probSum = new HashMap<>();
        for (String bucket : order) {
            stats.put(bucket, new int[2]);
            probSum.put(bucket, 0.0);
        }
        for (int i = 0; i < probabilities.size(); i++) {
            double p = probabilities.get(i);
            String bucket = ProbabilityModel.bucket(p);
            stats.get(bucket)[0]++;
            probSum.put(bucket, probSum.get(bucket) + p);
            if (Boolean.TRUE.equals(labels.get(i))) {
                stats.get(bucket)[1]++;
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (String bucket : order) {
            int[] s = stats.get(bucket);
            if (s[0] == 0) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("bucket", bucket);
            row.put("count", s[0]);
            row.put("actualAdmitRate", round4((double) s[1] / s[0]));
            row.put("avgProbability", round4(probSum.get(bucket) / s[0]));
            list.add(row);
        }
        return list;
    }

    /**
     * 对“是否录取”的布尔预测算准确率（基线方法）。
     */
    private Map<String, Object> evaluateBoolean(List<Boolean> preds, List<Boolean> labels) {
        int n = preds.size();
        Map<String, Object> metrics = new LinkedHashMap<>();
        if (n == 0) {
            metrics.put("size", 0);
            return metrics;
        }
        int correct = 0;
        for (int i = 0; i < n; i++) {
            if (Boolean.TRUE.equals(preds.get(i)) == Boolean.TRUE.equals(labels.get(i))) {
                correct++;
            }
        }
        metrics.put("size", n);
        metrics.put("accuracy", round4((double) correct / n));
        metrics.put("note", "基线：直接用最近一年门槛判断（不做预测）");
        return metrics;
    }

    /**
     * 分档校准：每 0.1 概率区间内的实际录取率。
     */
    private List<Map<String, Object>> calibration(List<Double> probabilities, List<Boolean> labels) {
        int bins = 10;
        int[] counts = new int[bins];
        int[] positives = new int[bins];
        double[] probSums = new double[bins];
        for (int i = 0; i < probabilities.size(); i++) {
            double p = probabilities.get(i);
            int bin = Math.min(bins - 1, (int) Math.floor(p * bins));
            counts[bin]++;
            probSums[bin] += p;
            if (Boolean.TRUE.equals(labels.get(i))) {
                positives[bin]++;
            }
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (int b = 0; b < bins; b++) {
            if (counts[b] == 0) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("range", String.format("%.1f-%.1f", b * 0.1, (b + 1) * 0.1));
            row.put("count", counts[b]);
            row.put("avgProbability", round4(probSums[b] / counts[b]));
            row.put("actualAdmitRate", round4((double) positives[b] / counts[b]));
            list.add(row);
        }
        return list;
    }

    /**
     * ROC AUC（Mann-Whitney U，概率相同取平均秩）。
     */
    private double auc(List<Double> probabilities, List<Boolean> labels) {
        int n = probabilities.size();
        List<int[]> order = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            order.add(new int[]{i});
        }
        order.sort((a, b) -> Double.compare(probabilities.get(a[0]), probabilities.get(b[0])));
        double[] ranks = new double[n];
        int i = 0;
        while (i < n) {
            int j = i;
            while (j + 1 < n && probabilities.get(order.get(j + 1)[0])
                    .equals(probabilities.get(order.get(i)[0]))) {
                j++;
            }
            double avgRank = (i + j) / 2.0 + 1;
            for (int k = i; k <= j; k++) {
                ranks[order.get(k)[0]] = avgRank;
            }
            i = j + 1;
        }
        double sumRankPos = 0;
        int nPos = 0;
        int nNeg = 0;
        for (int k = 0; k < n; k++) {
            if (Boolean.TRUE.equals(labels.get(k))) {
                sumRankPos += ranks[k];
                nPos++;
            } else {
                nNeg++;
            }
        }
        if (nPos == 0 || nNeg == 0) {
            return 0.5;
        }
        return (sumRankPos - nPos * (nPos + 1) / 2.0) / ((double) nPos * nNeg);
    }

    /**
     * 位次 -> 分数，使用目标年一分一段（按累计人数升序查找第一个 >= 位次的分数段）。
     */
    private Integer scoreForRank(int[] scoreValues, long[] cumulative, long rank) {
        for (int i = 0; i < cumulative.length; i++) {
            if (cumulative[i] >= rank) {
                return scoreValues[i];
            }
        }
        return null;
    }

    private Map<String, Object> config(ModelConfigService.Settings settings) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("weightRank", settings.weightRank());
        config.put("weightLine", settings.weightLine());
        config.put("thresholdBao", settings.thresholdBao());
        config.put("thresholdWen", settings.thresholdWen());
        config.put("yearDecay", ProbabilityModel.YEAR_DECAY);
        config.put("ratioRange", "0.7~1.3");
        return config;
    }

    private String key(Object school, Object major) {
        return String.valueOf(school) + KEY_SEP + String.valueOf(major);
    }

    private Long toLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private double round4(double v) {
        return Math.round(v * 10000) / 10000.0;
    }
}
