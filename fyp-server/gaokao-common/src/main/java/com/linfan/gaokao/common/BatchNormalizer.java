package com.linfan.gaokao.common;

import java.util.ArrayList;
import java.util.List;

/**
 * 批次名称归一化：部分省份的录取批次带 A段/B段/（国家专项）等后缀，
 * 而一分一段表中的批次控制线只按主批次名称记录，导致线差无法计算。
 * 这里提供“精确名 + 归一化名”的候选列表，用控制线回退匹配减少缺失。
 */
public final class BatchNormalizer {

    private BatchNormalizer() {
    }

    /**
     * 返回批次候选名（精确名在第一位，其余为归一化候选）。
     */
    public static List<String> candidates(String batch) {
        List<String> list = new ArrayList<>(4);
        if (batch == null || batch.isBlank()) {
            return list;
        }
        String exact = batch.trim();
        addIfAbsent(list, exact);
        String normalized = normalize(exact);
        addIfAbsent(list, normalized);
        return list;
    }

    /**
     * 归一化批次名：去掉括号备注、A/B/C…段、及预科等后缀。
     */
    public static String normalize(String batch) {
        if (batch == null || batch.isBlank()) {
            return null;
        }
        String s = batch.trim();
        // 去掉（国家专项）（地方专项）（高校专项）（特殊类型）（预科）（区域教育均衡发展专项）等备注
        s = s.replaceAll("[（(][^）)]*[）)]", "").trim();
        // 去掉“及预科”
        s = s.replace("及预科", "").trim();
        // 去掉 A段/B段/C段/D段/E段/F段/I段/A1段/A2段 等分段后缀（可多层）
        s = s.replaceAll("[A-Za-z]?[0-9]?段$", "").trim();
        s = s.replaceAll("[A-Za-z]?[0-9]?段$", "").trim();
        // 去掉“类本科批”等修饰（如“艺术类本科批”→“艺术类本科批”不处理；仅处理“普通类本科批”）
        if (s.startsWith("普通类") && s.length() > 3) {
            s = s.substring(3);
        }
        return s.isEmpty() ? batch.trim() : s;
    }

    private static void addIfAbsent(List<String> list, String value) {
        if (value != null && !value.isBlank() && !list.contains(value)) {
            list.add(value);
        }
    }
}
