package com.linfan.gaokao.recommend.service;

import com.linfan.gaokao.common.BatchNormalizer;
import com.linfan.gaokao.common.CategoryMapping;
import com.linfan.gaokao.recommend.mapper.ProbabilityDataMapper;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 线差计算器（模块7）。
 *
 * 线差 = 录取最低分 − 同批次控制线。线差法的意义是消除每年批次线波动带来的影响，
 * 是高考志愿分析中最常用的跨年可比指标之一。
 *
 * 兼容处理：
 *  - 新高考改革过渡省份：物理类/历史类查询历史年份时，按旧科类（理科/文科）回退；
 *  - 批次名带 A段/B段/（国家专项）等后缀时，按归一化批次名回退匹配控制线。
 */
@Service
public class LineDiffCalculator {

    private final ProbabilityDataMapper dataMapper;

    public LineDiffCalculator(ProbabilityDataMapper dataMapper) {
        this.dataMapper = dataMapper;
    }

    /**
     * 查询指定年份/批次控制线（科类、批次均支持回退）。
     */
    public Integer controlLine(String province, Integer examYear, String category, String batch) {
        List<String> categories = CategoryMapping.withAliases(category);
        for (String cat : categories) {
            for (String batchCandidate : BatchNormalizer.candidates(batch)) {
                Integer line = dataMapper.selectControlLine(province, examYear, cat, batchCandidate);
                if (line != null) {
                    return line;
                }
            }
        }
        return null;
    }

    /**
     * 计算线差（分数 - 批次线）。控制线缺失时返回 null。
     */
    public Integer lineDiff(String province, Integer examYear, String category, String batch, int score) {
        Integer line = controlLine(province, examYear, category, batch);
        return line == null ? null : score - line;
    }

    /**
     * 批量加载控制线，key = year|batch，供概率模型/回测使用。
     * 同时写入精确批次名与归一化批次名，查询端用 {@link #find(Map, int, String)} 回退。
     */
    public Map<String, Integer> controlLineMap(String province, String category,
                                               Integer fromYear, Integer toYear) {
        List<String> categories = CategoryMapping.withAliases(category);
        List<Map<String, Object>> rows = dataMapper.selectControlLines(province, categories, fromYear, toYear);
        Map<String, Integer> map = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object year = row.get("examYear");
            Object batch = row.get("batch");
            Object line = row.get("controlLine");
            if (year == null || batch == null || line == null) {
                continue;
            }
            int lineValue = ((Number) line).intValue();
            String yearKey = String.valueOf(year);
            map.put(yearKey + "|" + batch, lineValue);
            for (String candidate : BatchNormalizer.candidates(String.valueOf(batch))) {
                map.putIfAbsent(yearKey + "|" + candidate, lineValue);
            }
        }
        return map;
    }

    /**
     * 从控制线映射中查找：先精确匹配，再归一化批次匹配。
     */
    public Integer find(Map<String, Integer> controlLines, int year, String batch) {
        if (controlLines == null || batch == null) {
            return null;
        }
        Integer exact = controlLines.get(year + "|" + batch);
        if (exact != null) {
            return exact;
        }
        for (String candidate : BatchNormalizer.candidates(batch)) {
            Integer value = controlLines.get(year + "|" + candidate);
            if (value != null) {
                return value;
            }
        }
        return null;
    }
}
