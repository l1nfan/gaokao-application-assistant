package com.linfan.gaokao.common;

import java.util.ArrayList;
import java.util.List;

/**
 * 新高考改革过渡期的科类映射。
 *
 * 背景：云南、内蒙古、四川、宁夏、山西、河南、陕西、青海等省份 2025 年从
 * “理科/文科”切换到“物理类/历史类”，历史年份没有新科类数据。为保证这些省份
 * 的考生能使用概率/推荐/趋势功能，查询历史数据时按以下近似映射扩展：
 *   物理类 <-> 理科，历史类 <-> 文科。
 *
 * 注意：这是“近似映射”不是严格等价（考生群体与试卷不同），返回结果时应标注
 * “历史年份按旧科类近似映射，仅供参考”。
 */
public final class CategoryMapping {

    private CategoryMapping() {
    }

    /**
     * 返回当前科类 + 可兼容的历史科类（当前科类永远在第一位）。
     */
    public static List<String> withAliases(String category) {
        List<String> list = new ArrayList<>(2);
        if (category == null || category.isBlank()) {
            return list;
        }
        String current = category.trim();
        list.add(current);
        String alias = aliasOf(current);
        if (alias != null && !alias.equals(current)) {
            list.add(alias);
        }
        return list;
    }

    /**
     * 科类别名：物理类->理科、历史类->文科、理科->物理类、文科->历史类；其他科类无别名。
     */
    public static String aliasOf(String category) {
        if (category == null) {
            return null;
        }
        return switch (category.trim()) {
            case "物理类" -> "理科";
            case "历史类" -> "文科";
            case "理科" -> "物理类";
            case "文科" -> "历史类";
            default -> null;
        };
    }

    /**
     * 结果提示文案；无法映射时返回 null。
     */
    public static String mappingNote(String category) {
        String alias = aliasOf(category);
        if (alias == null) {
            return null;
        }
        return "该省 2025 年起科类改革，历史年份按「" + alias + "」数据近似映射（仅供参考）";
    }
}
