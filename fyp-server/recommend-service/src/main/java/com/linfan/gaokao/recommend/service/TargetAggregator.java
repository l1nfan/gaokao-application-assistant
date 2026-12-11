package com.linfan.gaokao.recommend.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 院校专业历史录取门槛聚合器。
 *
 * 概率内核不再只使用 SQL 里的“最容易录取一条”，而是把同院校同专业的原始记录
 * 拉回内存后按策略聚合，支持：
 * - EASIEST：最容易录取（min_rank 最大），兼容旧行为；
 * - HARDEST：最难录取（min_rank 最小），偏保守；
 * - MEDIAN：按 min_rank 排序后取中位数，降低单一专业组/特殊项目的极端影响。
 *
 * 聚合时优先选择非中外合作/国际班/高收费项目；如果该专业只有特殊项目，
 * 才回退到特殊项目。
 */
public final class TargetAggregator {

    public static final String EASIEST = "EASIEST";
    public static final String HARDEST = "HARDEST";
    public static final String MEDIAN = "MEDIAN";
    private static final String KEY_SEP = "\u0001";

    private TargetAggregator() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return EASIEST;
        }
        String value = raw.trim().toUpperCase();
        return switch (value) {
            case HARDEST, MEDIAN -> value;
            default -> EASIEST;
        };
    }

    /** 按院校+专业聚合某一年全部目标。 */
    public static List<Map<String, Object>> aggregateYearRows(List<Map<String, Object>> rows,
                                                              String strategy) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = text(row.get("schoolName")) + KEY_SEP + text(row.get("majorName"));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        List<Map<String, Object>> result = new ArrayList<>(groups.size());
        for (List<Map<String, Object>> group : groups.values()) {
            result.add(choose(group, strategy));
        }
        return result;
    }

    /** 按年份+院校+专业聚合单个专业的历史行（用于概率评估）。 */
    public static List<Map<String, Object>> aggregateHistoryRows(List<Map<String, Object>> rows,
                                                                 String strategy) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String key = text(row.get("examYear")) + KEY_SEP
                    + text(row.get("schoolName")) + KEY_SEP + text(row.get("majorName"));
            groups.computeIfAbsent(key, k -> new ArrayList<>()).add(row);
        }
        List<Map<String, Object>> result = new ArrayList<>(groups.size());
        for (List<Map<String, Object>> group : groups.values()) {
            result.add(choose(group, strategy));
        }
        result.sort(Comparator.comparingInt(row -> intValue(row.get("examYear"))));
        return result;
    }

    private static Map<String, Object> choose(List<Map<String, Object>> rows, String strategy) {
        List<Map<String, Object>> normal = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (!isSpecial(text(row.get("majorNote")))) {
                normal.add(row);
            }
        }
        List<Map<String, Object>> pool = normal.isEmpty() ? new ArrayList<>(rows) : normal;
        pool.sort(Comparator
                .comparingInt((Map<String, Object> row) -> intValue(row.get("minRank")))
                .thenComparingInt(row -> intValue(row.get("minScore"))));
        String normalized = normalize(strategy);
        int index = switch (normalized) {
            case HARDEST -> 0;
            case MEDIAN -> (pool.size() - 1) / 2;
            default -> pool.size() - 1;
        };
        return pool.get(index);
    }

    private static boolean isSpecial(String note) {
        if (note == null) {
            return false;
        }
        return note.contains("中外合作") || note.contains("国际班")
                || note.contains("学分互认") || note.contains("高收费")
                || note.contains("中外");
    }

    private static int intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
