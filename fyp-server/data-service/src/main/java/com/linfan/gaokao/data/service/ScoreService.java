package com.linfan.gaokao.data.service;

import com.linfan.gaokao.common.BatchNormalizer;
import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.PageResult;
import com.linfan.gaokao.data.dto.OptionVO;
import com.linfan.gaokao.data.mapper.MajorAdmissionScoreMapper;
import com.linfan.gaokao.data.mapper.ScoreRankingMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 录取数据检索服务（模块5）。
 *
 * 以专业粒度录取表 major_admission_score 为主，结合 score_ranking 的批次控制线计算“线差”。
 */
@Service
public class ScoreService {

    private final MajorAdmissionScoreMapper scoreMapper;
    private final ScoreRankingMapper rankingMapper;

    public ScoreService(MajorAdmissionScoreMapper scoreMapper, ScoreRankingMapper rankingMapper) {
        this.scoreMapper = scoreMapper;
        this.rankingMapper = rankingMapper;
    }

    /**
     * 录取数据统一检索。
     *
     * @param minScore/maxScore 最低分区间（闭区间，可为 null）
     * @param minRank/maxRank   最低位次区间（闭区间，可为 null）
     * @param sortBy            scoreDesc（默认）/ scoreAsc / rankAsc / rankDesc / enrollDesc
     */
    public PageResult<Map<String, Object>> page(String province, Integer examYear, String category,
                                                String batch, Integer minScore, Integer maxScore,
                                                Integer minRank, Integer maxRank,
                                                String schoolKeyword, String majorKeyword,
                                                String subjectRequirement,
                                                Integer is985, Integer is211,
                                                String sortBy, long page, long size) {
        String p = trim(province);
        String c = trim(category);
        String b = trim(batch);
        if (minScore != null && maxScore != null && minScore > maxScore) {
            throw new BizException("分数区间不合法：最低分不能大于最高分");
        }
        if (minRank != null && maxRank != null && minRank > maxRank) {
            throw new BizException("位次区间不合法：起始位次不能大于结束位次");
        }
        long offset = (page - 1) * size;
        List<Map<String, Object>> records = scoreMapper.selectScorePage(
                p, examYear, c, b, minScore, maxScore, minRank, maxRank,
                trim(schoolKeyword), trim(majorKeyword), trim(subjectRequirement),
                is985, is211, sortBy, offset, size);
        long total = scoreMapper.countScorePage(
                p, examYear, c, b, minScore, maxScore, minRank, maxRank,
                trim(schoolKeyword), trim(majorKeyword), trim(subjectRequirement), is985, is211);
        enrichAgainstControlLine(records, p, examYear);
        return PageResult.of(total, page, size, records);
    }

    /**
     * 录取检索筛选器选项。
     */
    public Map<String, List<OptionVO>> filterOptions(String province, Integer examYear) {
        String p = trim(province);
        Map<String, List<OptionVO>> options = new LinkedHashMap<>();
        options.put("provinces", toOptions(scoreMapper.selectProvinceOptions()));
        options.put("years", toOptions(scoreMapper.selectYearOptions()));
        options.put("categories", toOptions(scoreMapper.selectCategoryOptions(p, examYear)));
        options.put("batches", toOptions(scoreMapper.selectBatchOptions(p, examYear, null)));
        return options;
    }

    /**
     * 用一分一段表中的批次控制线补全每条录取记录的“批次线”与“线差”。
     */
    private void enrichAgainstControlLine(List<Map<String, Object>> records,
                                          String province, Integer examYear) {
        if (records == null || records.isEmpty()) {
            return;
        }
        String p = province;
        Integer y = examYear;
        if (p == null || y == null) {
            // 记录跨省/跨年时，取出全部控制线映射（数据量很小：按省+年+科类+批次分组）
            p = null;
            y = null;
        }
        List<Map<String, Object>> lines = rankingMapper.selectControlLineRows(p, y);
        Map<String, Integer> controlLineMap = new HashMap<>();
        for (Map<String, Object> line : lines) {
            Integer lineValue = toInt(line.get("controlLine"));
            if (lineValue == null) {
                continue;
            }
            // 精确批次名 + 归一化批次名（如“本科二批A段”→“本科二批”）都建立映射，
            // 减少因批次后缀导致线差无法计算的情况
            for (String batchCandidate : BatchNormalizer.candidates(
                    line.get("batch") == null ? null : String.valueOf(line.get("batch")))) {
                controlLineMap.putIfAbsent(controlKey(line.get("province"), line.get("examYear"),
                        line.get("category"), batchCandidate), lineValue);
            }
        }
        for (Map<String, Object> record : records) {
            Integer controlLine = null;
            Object recordBatch = record.get("batch");
            for (String batchCandidate : BatchNormalizer.candidates(
                    recordBatch == null ? null : String.valueOf(recordBatch))) {
                controlLine = controlLineMap.get(controlKey(record.get("province"), record.get("examYear"),
                        record.get("category"), batchCandidate));
                if (controlLine != null) {
                    break;
                }
            }
            record.put("controlLine", controlLine);
            Integer minScore = toInt(record.get("minScore"));
            if (controlLine != null && minScore != null) {
                record.put("lineDiff", minScore - controlLine);
            } else {
                record.put("lineDiff", null);
            }
        }
    }

    private String controlKey(Object province, Object examYear, Object category, Object batch) {
        return String.valueOf(province) + "|" + String.valueOf(examYear) + "|"
                + String.valueOf(category) + "|" + String.valueOf(batch);
    }

    private Integer toInt(Object value) {
        if (value == null) {
            return null;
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

    private String trim(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private List<OptionVO> toOptions(List<Map<String, Object>> rows) {
        List<OptionVO> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object value = row.get("value");
            Object count = row.get("count");
            list.add(new OptionVO(value == null ? null : String.valueOf(value),
                    count == null ? null : ((Number) count).longValue()));
        }
        return list;
    }
}
