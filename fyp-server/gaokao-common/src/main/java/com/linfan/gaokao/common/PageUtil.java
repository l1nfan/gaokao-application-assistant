package com.linfan.gaokao.common;

/**
 * 分页参数安全边界：防止 page=0/负数导致 SQL LIMIT 语法错误，
 * 同时限制最大页码与每页数量，避免深分页全表扫描造成慢查询。
 */
public final class PageUtil {

    /** 单页最大记录数 */
    public static final long MAX_SIZE = 100L;
    /** 最大页码（配合 MAX_SIZE，最坏偏移量约 2 万行） */
    public static final long MAX_PAGE = 200L;

    private PageUtil() {
    }

    public static long page(long page) {
        if (page < 1) {
            return 1;
        }
        return Math.min(page, MAX_PAGE);
    }

    public static long size(long size) {
        if (size < 1) {
            return 1;
        }
        return Math.min(size, MAX_SIZE);
    }
}
