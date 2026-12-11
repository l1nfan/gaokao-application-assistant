package com.linfan.gaokao.recommend.service;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.CategoryMapping;
import com.linfan.gaokao.common.UserContext;
import com.linfan.gaokao.recommend.dto.RecommendRequest;
import com.linfan.gaokao.recommend.mapper.ProbabilityDataMapper;
import com.linfan.gaokao.recommend.mapper.ProfileDataMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 志愿智能推荐服务（模块8）。
 *
 * 思路：以目标年上一年（如 2025 考生用 2024 年数据）的全部院校专业为候选池，
 * 结合考生档案与偏好（专业关键字/地域/批次/层次/选科/是否排除高收费项目）过滤，
 * 用概率内核计算每个候选的录取概率，再按冲/稳/保三层输出推荐清单。
 *
 * 候选池按省份+科类+年份批量加载（每省每年约 1 万条，4 年共 4 万条），在内存中完成
 * 概率计算与过滤，避免逐个候选项查询数据库造成的 N+1 问题；结果缓存 5 分钟。
 */
@Service
public class RecommendationService {

    private static final int DEFAULT_LIMIT = 10;
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;
    private static final int MAX_CACHE_ENTRIES = 24;

    private final ProbabilityDataMapper dataMapper;
    private final ProfileDataMapper profileMapper;
    private final RankConverter rankConverter;
    private final LineDiffCalculator lineDiffCalculator;
    private final ModelConfigService modelConfigService;

    private final Map<String, CachedRows> yearCache = new ConcurrentHashMap<>();

    private record CachedRows(List<Map<String, Object>> rows, long timestamp) {
    }

    public RecommendationService(ProbabilityDataMapper dataMapper, ProfileDataMapper profileMapper,
                                 RankConverter rankConverter, LineDiffCalculator lineDiffCalculator,
                                 ModelConfigService modelConfigService) {
        this.dataMapper = dataMapper;
        this.profileMapper = profileMapper;
        this.rankConverter = rankConverter;
        this.lineDiffCalculator = lineDiffCalculator;
        this.modelConfigService = modelConfigService;
    }

    /**
     * 生成分层推荐清单。
     */
    public Map<String, Object> recommend(RecommendRequest request) {
        // 游客允许直接使用推荐：没有登录用户时按空档案处理，全部条件从请求表单读取
        Long userId = UserContext.getUserId();
        Map<String, Object> profile = userId == null ? new HashMap<>() : profileMapper.selectByUserId(userId);
        if (profile == null) {
            profile = new HashMap<>();
        }

        String province = firstText(request.getProvince(), profile.get("province"));
        String category = firstText(request.getCategory(), profile.get("category"));
        Integer examYear = request.getExamYear() != null
                ? request.getExamYear() : toInt(profile.get("examYear"));
        if (examYear == null) {
            examYear = 2025;
        }
        Integer score = request.getScore() != null ? request.getScore() : toInt(profile.get("score"));
        Integer rank = request.getRank() != null ? request.getRank() : toInt(profile.get("rankNo"));
        if (!StringUtils.hasText(province) || !StringUtils.hasText(category)) {
            throw new BizException("请先完善考生档案，或手动填写高考省份与科类");
        }
        if (score == null && rank == null) {
            throw new BizException("请先完善考生档案，或填写高考分数/位次");
        }
        province = province.trim();
        category = category.trim();
        // 仅当该省确实存在该科类时，才允许把历史年份映射到旧科类；
        // 例如广东没有“理科”，用户传“理科”应提示可用科类，而不是按物理类出结果。
        boolean categorySupported = dataMapper.countCategory(province, category) > 0;

        Integer candidateRank = rank;
        if (candidateRank == null) {
            candidateRank = rankConverter.rankByScore(province, examYear, category, score);
            if (candidateRank == null) {
                throw new BizException("未找到该分数在 " + examYear + " 年的一分一段数据"
                        + "（西藏等少数省份暂未提供一分一段表，暂无法推荐）");
            }
        }
        Integer candidateScore = score;
        if (candidateScore == null) {
            candidateScore = rankConverter.scoreValueByRank(province, examYear, category, candidateRank);
        }

        ModelConfigService.Settings settings = modelConfigService.settings();
        List<String> preferredProvinces = splitPreference(profile.get("preferredProvinces"));
        List<String> preferredMajors = splitPreference(profile.get("preferredMajors"));
        // 新高考改革过渡省份：物理类↔理科、历史类↔文科，历史年份合并查询
        List<String> historyCategories = categorySupported
                ? CategoryMapping.withAliases(category) : List.of(category);
        boolean mappedHistory = false;
        int fromYear = examYear - 3;
        int toYear = examYear - 1;
        Map<Integer, Map<String, Map<String, Object>>> historyByYear = new LinkedHashMap<>();
        String aggregateStrategy = settings.aggregateStrategy();
        for (int year = fromYear; year <= toYear; year++) {
            Map<String, Map<String, Object>> rowsByKey = new HashMap<>();
            List<Map<String, Object>> aggregated = loadYearTargets(
                    province, historyCategories, year, aggregateStrategy);
            for (Map<String, Object> row : aggregated) {
                Object rowCategory = row.get("category");
                if (rowCategory != null && !category.equals(String.valueOf(rowCategory))) {
                    mappedHistory = true;
                }
                rowsByKey.put(key(row.get("schoolName"), row.get("majorName")), row);
            }
            historyByYear.put(year, rowsByKey);
        }
        // 候选池使用近三年数据的并集，并为每个院校专业选取“最近有数据的年份”作为基准。
        // 这样某专业 2024 年缺席但 2023 年有数据时，仍能被推荐，而不是整条丢失。
        Map<String, Map<String, Object>> base = new LinkedHashMap<>();
        Map<String, Integer> baseYearByKey = new HashMap<>();
        for (int year = toYear; year >= fromYear; year--) {
            Map<String, Map<String, Object>> rows = historyByYear.get(year);
            if (rows == null) {
                continue;
            }
            for (Map.Entry<String, Map<String, Object>> entry : rows.entrySet()) {
                if (!base.containsKey(entry.getKey())) {
                    base.put(entry.getKey(), entry.getValue());
                    baseYearByKey.put(entry.getKey(), year);
                }
            }
        }
        if (base.isEmpty()) {
            List<String> available = dataMapper.selectCategories(province, toYear);
            int rankingCount = dataMapper.countRanking(province, toYear, historyCategories);
            StringBuilder message = new StringBuilder();
            message.append("暂无 ").append(toYear).append(" 年该省份的录取数据");
            if (!categorySupported) {
                if (available != null && !available.isEmpty()) {
                    message.append("；该省可用科类：").append(String.join("、", available))
                            .append("。您选择的「").append(category).append("」在该省没有数据");
                } else {
                    message.append("，请检查省份/年份是否选择正确");
                }
            } else if (rankingCount == 0) {
                message.append("（该省份暂未提供一分一段/位次数据，如西藏，暂无法进行推荐评估）");
            } else if (available != null && !available.isEmpty()) {
                message.append("；该省 ").append(toYear).append(" 年可用科类：")
                        .append(String.join("、", available));
                if (!available.contains(category)) {
                    message.append("。您选择的「").append(category)
                            .append("」在该省没有数据（新高考省份通常为物理类/历史类，旧高考省份为理科/文科）");
                }
            } else {
                message.append("，请检查省份/年份是否选择正确");
            }
            throw new BizException(message.toString());
        }
        Map<String, Integer> controlLines = lineDiffCalculator.controlLineMap(
                province, category, fromYear, examYear);

        List<Map<String, Object>> scored = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> entry : base.entrySet()) {
            Map<String, Object> baseRow = entry.getValue();
            if (!matchesFilters(baseRow, request, preferredProvinces, preferredMajors)) {
                continue;
            }
            List<Double> rankValues = new ArrayList<>();
            List<Integer> rankYears = new ArrayList<>();
            List<Double> diffValues = new ArrayList<>();
            List<Integer> diffYears = new ArrayList<>();
            Integer latestDiff = null;
            String latestBatch = null;
            int latestYear = 0;
            int historyCount = 0;
            for (int year = fromYear; year <= toYear; year++) {
                Map<String, Object> row = historyByYear.get(year).get(entry.getKey());
                if (row == null) {
                    continue;
                }
                Integer minRank = toInt(row.get("minRank"));
                Integer minScore = toInt(row.get("minScore"));
                if (minRank == null) {
                    continue;
                }
                historyCount++;
                rankValues.add(minRank.doubleValue());
                rankYears.add(year);
                String batch = row.get("batch") == null ? null : String.valueOf(row.get("batch"));
                Integer controlLine = lineDiffCalculator.find(controlLines, year, batch);
                if (controlLine != null && minScore != null) {
                    int diff = minScore - controlLine;
                    diffValues.add((double) diff);
                    diffYears.add(year);
                    if (year > latestYear) {
                        latestYear = year;
                        latestBatch = batch;
                        latestDiff = diff;
                    }
                }
            }
            if (historyCount < 2) {
                continue;
            }
            // 位次法
            ProbabilityModel.WeightedStats rankStats =
                    ProbabilityModel.weightedStats(rankValues, rankYears, examYear);
            int predictedRank = toInt(baseRow.get("minRank")) == null ? 0 : toInt(baseRow.get("minRank"));
            if (predictedRank <= 0) {
                continue;
            }
            double sigmaRank = ProbabilityModel.sigmaRankFloor(rankStats, 0.05, 50.0);
            double pRank = ProbabilityModel.rankProbability(candidateRank, predictedRank, sigmaRank);

            // 线差法
            Double pLine = null;
            Integer predictedCutoffScore = null;
            if (latestDiff != null && latestBatch != null && candidateScore != null) {
                ProbabilityModel.WeightedStats diffStats =
                        ProbabilityModel.weightedStats(diffValues, diffYears, examYear);
                Integer targetControlLine = lineDiffCalculator.find(controlLines, examYear, latestBatch);
                if (targetControlLine == null) {
                    targetControlLine = lineDiffCalculator.find(controlLines, latestYear, latestBatch);
                }
                if (targetControlLine != null) {
                    predictedCutoffScore = targetControlLine + latestDiff;
                    double sigmaScore = ProbabilityModel.sigmaScoreFloor(diffStats, 6.0);
                    pLine = ProbabilityModel.scoreProbability(candidateScore, predictedCutoffScore, sigmaScore);
                }
            }
            double probability = ProbabilityModel.combine(
                    pRank, pLine, settings.weightRank(), settings.weightLine());
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("schoolName", baseRow.get("schoolName"));
            item.put("majorName", baseRow.get("majorName"));
            item.put("batch", baseRow.get("batch"));
            item.put("schoolProvince", baseRow.get("schoolProvince"));
            item.put("is985", baseRow.get("is985"));
            item.put("is211", baseRow.get("is211"));
            item.put("subjectRequirement", baseRow.get("subjectRequirement"));
            item.put("baseYear", baseYearByKey.getOrDefault(entry.getKey(), toYear));
            item.put("baseMinScore", baseRow.get("minScore"));
            item.put("baseMinRank", baseRow.get("minRank"));
            item.put("predictedRank", predictedRank);
            item.put("predictedCutoffScore", predictedCutoffScore);
            item.put("probability", Math.round(probability * 1000) / 1000.0);
            item.put("probabilityPercent", Math.round(probability * 1000) / 10.0);
            item.put("bucket", ProbabilityModel.bucket(probability, settings.thresholdBao(), settings.thresholdWen()));
            item.put("pRank", Math.round(pRank * 1000) / 1000.0);
            item.put("pLine", pLine == null ? null : Math.round(pLine * 1000) / 1000.0);
            scored.add(item);
        }

        if (scored.isEmpty()) {
            List<String> activeFilters = new ArrayList<>();
            if (StringUtils.hasText(request.getMajorKeyword())) {
                activeFilters.add("专业关键词“" + request.getMajorKeyword() + "”");
            }
            if (StringUtils.hasText(request.getSchoolKeyword())) {
                activeFilters.add("院校关键词“" + request.getSchoolKeyword() + "”");
            }
            if (StringUtils.hasText(request.getSchoolProvince())) {
                activeFilters.add("地域“" + request.getSchoolProvince() + "”");
            }
            if (StringUtils.hasText(request.getBatch())) {
                activeFilters.add("批次“" + request.getBatch() + "”");
            }
            if (StringUtils.hasText(request.getSubjectRequirement())) {
                activeFilters.add("选科要求“" + request.getSubjectRequirement() + "”");
            }
            if (request.getIs985() != null) {
                activeFilters.add("985");
            }
            if (request.getIs211() != null) {
                activeFilters.add("211");
            }
            if (Boolean.TRUE.equals(request.getExcludeSpecial())) {
                activeFilters.add("排除中外合作/国际班");
            }
            if (preferredProvinces != null && !preferredProvinces.isEmpty()
                    && !StringUtils.hasText(request.getSchoolProvince())) {
                activeFilters.add("家庭意向省份“" + String.join("、", preferredProvinces) + "”");
            }
            if (preferredMajors != null && !preferredMajors.isEmpty()
                    && !StringUtils.hasText(request.getMajorKeyword())) {
                activeFilters.add("家庭意向专业“" + String.join("、", preferredMajors) + "”");
            }
            // 记录“只差选科要求”的目标：例如北大数学类实际要求“再选化学”，
            // 用户筛选“再选不限”时提示具体差异，而不是只说没有结果。
            List<String> subjectMismatches = new ArrayList<>();
            if (StringUtils.hasText(request.getSubjectRequirement())) {
                for (Map<String, Object> row : base.values()) {
                    if (!matchesFilters(row, request, preferredProvinces, preferredMajors, false)) {
                        continue;
                    }
                    String actual = str(row.get("subjectRequirement"));
                    if (actual != null && actual.contains(request.getSubjectRequirement().trim())) {
                        continue;
                    }
                    String label = (str(row.get("schoolName")) == null ? "未知院校" : str(row.get("schoolName")))
                            + " " + (str(row.get("majorName")) == null ? "未知专业" : str(row.get("majorName")))
                            + "（数据要求：" + (actual == null ? "未公布" : actual) + "）";
                    if (!subjectMismatches.contains(label)) {
                        subjectMismatches.add(label);
                    }
                    if (subjectMismatches.size() >= 3) {
                        break;
                    }
                }
            }
            StringBuilder message = new StringBuilder("没有符合条件的推荐结果");
            if (!activeFilters.isEmpty()) {
                message.append("（当前筛选：").append(String.join("、", activeFilters)).append("）");
            }
            if (!subjectMismatches.isEmpty()) {
                message.append("；但目标在数据中的选科要求为：")
                        .append(String.join("、", subjectMismatches))
                        .append("，与当前筛选「").append(request.getSubjectRequirement().trim())
                        .append("」不一致。请清空选科要求或选择实际要求后重试");
            } else {
                message.append("。建议：清空或放宽选科要求/专业关键词/地域/批次等条件，或更换科类后重试");
            }
            throw new BizException(message.toString());
        }

        int limit = request.getLimitPerLayer() == null || request.getLimitPerLayer() <= 0
                ? settings.defaultLimit() : Math.min(request.getLimitPerLayer(), 30);
        List<Map<String, Object>> chong = sortAndLimit(scored, "冲", limit);
        List<Map<String, Object>> wen = sortAndLimit(scored, "稳", limit);
        List<Map<String, Object>> bao = sortAndLimit(scored, "保", limit);

        Map<String, Object> layers = new LinkedHashMap<>();
        layers.put("chong", layer("冲", chong));
        layers.put("wen", layer("稳", wen));
        layers.put("bao", layer("保", bao));

        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> candidate = new LinkedHashMap<>();
        candidate.put("province", province);
        candidate.put("category", category);
        candidate.put("examYear", examYear);
        candidate.put("score", candidateScore);
        candidate.put("rank", candidateRank);
        candidate.put("subjectChoice", profile.get("subjectChoice"));
        candidate.put("fromProfile", profile != null && !profile.isEmpty());
        result.put("candidate", candidate);
        result.put("baseYear", toYear);
        result.put("candidatePool", base.size());
        result.put("matchedCount", scored.size());
        result.put("limitPerLayer", limit);
        result.put("layers", layers);
        result.put("filters", filtersEcho(request));
        Map<String, Object> appliedPreferences = new LinkedHashMap<>();
        if (preferredProvinces != null && !preferredProvinces.isEmpty()) {
            appliedPreferences.put("provinces", preferredProvinces);
        }
        if (preferredMajors != null && !preferredMajors.isEmpty()) {
            appliedPreferences.put("majors", preferredMajors);
        }
        if (!appliedPreferences.isEmpty()) {
            result.put("preferencesApplied", appliedPreferences);
            result.put("preferenceNote", profile.get("preferenceNote"));
        }
        if (mappedHistory) {
            result.put("historyMappingNote", CategoryMapping.mappingNote(category));
        }
        result.put("note", "推荐基于近三年录取数据与概率内核生成，仅供参考；概率相同的排序可能因数据更新变化");
        return result;
    }

    private List<Map<String, Object>> sortAndLimit(List<Map<String, Object>> scored, String bucket, int limit) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> item : scored) {
            if (bucket.equals(item.get("bucket"))) {
                list.add(item);
            }
        }
        if ("保".equals(bucket)) {
            // 保底档概率普遍接近 100%，按预测门槛位次从难到易排序，优先展示与考生最接近的保底选项
            list.sort((a, b) -> Integer.compare(toIntSafe(a.get("predictedRank")), toIntSafe(b.get("predictedRank"))));
        } else {
            list.sort(Comparator.comparingDouble((Map<String, Object> m) ->
                    ((Number) m.get("probability")).doubleValue()).reversed());
        }
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    private int toIntSafe(Object value) {
        Integer v = toInt(value);
        return v == null ? Integer.MAX_VALUE : v;
    }

    private Map<String, Object> layer(String label, List<Map<String, Object>> items) {
        Map<String, Object> layer = new LinkedHashMap<>();
        layer.put("label", label);
        layer.put("count", items.size());
        layer.put("items", items);
        return layer;
    }

    private Map<String, Object> filtersEcho(RecommendRequest request) {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("majorKeyword", request.getMajorKeyword());
        filters.put("schoolKeyword", request.getSchoolKeyword());
        filters.put("schoolProvince", request.getSchoolProvince());
        filters.put("batch", request.getBatch());
        filters.put("subjectRequirement", request.getSubjectRequirement());
        filters.put("is985", request.getIs985());
        filters.put("is211", request.getIs211());
        filters.put("excludeSpecial", request.getExcludeSpecial());
        return filters;
    }

    private boolean matchesFilters(Map<String, Object> row, RecommendRequest request,
                                   List<String> preferredProvinces, List<String> preferredMajors) {
        return matchesFilters(row, request, preferredProvinces, preferredMajors, true);
    }

    /**
     * @param checkSubject 是否校验“专业选科要求”筛选；生成失败提示时用 false
     *                     找出仅因选科要求不一致被排除的目标，给用户具体提示。
     */
    private boolean matchesFilters(Map<String, Object> row, RecommendRequest request,
                                   List<String> preferredProvinces, List<String> preferredMajors,
                                   boolean checkSubject) {
        String majorName = str(row.get("majorName"));
        String schoolName = str(row.get("schoolName"));
        String schoolProvince = str(row.get("schoolProvince"));
        String batch = str(row.get("batch"));
        String subjectRequirement = str(row.get("subjectRequirement"));
        String majorNote = str(row.get("majorNote"));
        if (StringUtils.hasText(request.getMajorKeyword())) {
            if (majorName == null || !majorName.contains(request.getMajorKeyword().trim())) {
                return false;
            }
        } else if (preferredMajors != null && !preferredMajors.isEmpty()) {
            if (majorName == null) {
                return false;
            }
            boolean matched = false;
            for (String major : preferredMajors) {
                if (majorName.contains(major)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        if (StringUtils.hasText(request.getSchoolKeyword())
                && (schoolName == null || !schoolName.contains(request.getSchoolKeyword().trim()))) {
            return false;
        }
        if (StringUtils.hasText(request.getSchoolProvince())) {
            if (!request.getSchoolProvince().trim().equals(schoolProvince)) {
                return false;
            }
        } else if (preferredProvinces != null && !preferredProvinces.isEmpty()
                && !preferredProvinces.contains(schoolProvince)) {
            return false;
        }
        if (StringUtils.hasText(request.getBatch()) && !request.getBatch().trim().equals(batch)) {
            return false;
        }
        if (checkSubject && StringUtils.hasText(request.getSubjectRequirement())
                && (subjectRequirement == null
                || !subjectRequirement.contains(request.getSubjectRequirement().trim()))) {
            return false;
        }
        if (request.getIs985() != null && !request.getIs985().equals(toInt(row.get("is985")))) {
            return false;
        }
        if (request.getIs211() != null && !request.getIs211().equals(toInt(row.get("is211")))) {
            return false;
        }
        if (Boolean.TRUE.equals(request.getExcludeSpecial()) && majorNote != null
                && (majorNote.contains("中外合作") || majorNote.contains("国际班")
                || majorNote.contains("学分互认") || majorNote.contains("高收费")
                || majorNote.contains("中外"))) {
            return false;
        }
        return true;
    }

    private List<Map<String, Object>> loadYearTargets(String province, List<String> categories,
                                                     int year, String strategy) {
        String categoryKey = String.join(",", categories);
        String cacheKey = province + "|" + categoryKey + "|" + year + "|" + strategy;
        CachedRows cached = yearCache.get(cacheKey);
        long now = System.currentTimeMillis();
        long ttl = modelConfigService.settings().cacheTtlMs();
        if (cached != null && now - cached.timestamp() < ttl) {
            return cached.rows();
        }
        List<Map<String, Object>> rows = TargetAggregator.aggregateYearRows(
                dataMapper.selectYearTargets(province, categories, year), strategy);
        if (yearCache.size() > MAX_CACHE_ENTRIES) {
            yearCache.clear();
        }
        yearCache.put(cacheKey, new CachedRows(rows, now));
        return rows;
    }

    private Long currentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException("请先登录");
        }
        return userId;
    }

    private String firstText(String value, Object fallback) {
        if (StringUtils.hasText(value)) {
            return value.trim();
        }
        return fallback == null ? null : String.valueOf(fallback);
    }

    private String str(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    /**
     * 家庭偏好以逗号/顿号/分号/空白分隔，去重后保留顺序。
     */
    private List<String> splitPreference(Object value) {
        List<String> result = new ArrayList<>();
        if (value == null) {
            return result;
        }
        for (String part : String.valueOf(value).split("[,，、;；\\s]+")) {
            String item = part.trim();
            if (!item.isEmpty() && !result.contains(item)) {
                result.add(item);
            }
        }
        return result;
    }

    private Integer toInt(Object value) {
        if (value == null) {
            return null;
        }
        // MySQL Connector/J 默认把 TINYINT(1) 映射成 Boolean（is_985 / is_211 等列）
        if (value instanceof Boolean) {
            return ((Boolean) value) ? 1 : 0;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String key(Object school, Object major) {
        return String.valueOf(school) + "\u0001" + String.valueOf(major);
    }
}
