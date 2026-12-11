package com.linfan.gaokao.data.service;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.CategoryMapping;
import jakarta.annotation.PreDestroy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 管理后台-数据统计/参数配置/数据维护服务（模块10）。
 *
 * 性能优化：
 *  1) 各表 COUNT(*) 等查询并发执行（连接池配合）；
 *  2) 统计/趋势结果做短 TTL 缓存，避免每次进后台都全表扫描；
 *  3) 科类选项按省份动态返回，避免前端选到该省不存在的科类。
 */
@Service
public class AdminDataService {

    private static final long STATS_TTL_MS = 60_000L;
    private static final long TREND_TTL_MS = 120_000L;
    private static final long OPTIONS_TTL_MS = 300_000L;

    private final JdbcTemplate jdbc;
    private final ExecutorService executor = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "admin-data");
        t.setDaemon(true);
        return t;
    });
    private final Map<String, CachedValue> cache = new ConcurrentHashMap<>();
    /** 聚合表重建互斥标记，避免并发 DROP/CREATE 导致专业检索表不存在 */
    private final AtomicBoolean refreshingMajorStats = new AtomicBoolean(false);

    private record CachedValue(Object value, long timestamp) {
    }

    public AdminDataService(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    /**
     * 数据总览：各表行数与覆盖范围（并发查询 + 60s 缓存）。
     */
    public Map<String, Object> stats() {
        Map<String, Object> cached = getCache("stats", STATS_TTL_MS);
        if (cached != null) {
            return cached;
        }
        String[] tables = {"university", "school_admission_score", "major_admission_score",
                "enrollment_plan", "score_ranking", "major_stats", "sys_user", "volunteer_plan", "volunteer_item"};
        Map<String, CompletableFuture<Long>> tableFutures = new LinkedHashMap<>();
        for (String table : tables) {
            tableFutures.put(table, CompletableFuture.supplyAsync(() -> count(table), executor));
        }
        CompletableFuture<Long> provinces = CompletableFuture.supplyAsync(
                () -> queryLong("SELECT COUNT(DISTINCT province) FROM major_admission_score"), executor);
        CompletableFuture<Long> years = CompletableFuture.supplyAsync(
                () -> queryLong("SELECT COUNT(DISTINCT exam_year) FROM major_admission_score"), executor);
        CompletableFuture<Long> schools = CompletableFuture.supplyAsync(
                () -> queryLong("SELECT COUNT(DISTINCT school_name) FROM major_admission_score"), executor);
        CompletableFuture<Long> majors = CompletableFuture.supplyAsync(
                () -> queryLong("SELECT COUNT(DISTINCT major_name) FROM major_admission_score"), executor);
        CompletableFuture<Long> rankingProvinces = CompletableFuture.supplyAsync(
                () -> queryLong("SELECT COUNT(DISTINCT province) FROM score_ranking"), executor);
        CompletableFuture<Object> refreshedAt = CompletableFuture.supplyAsync(
                () -> queryOne("SELECT MAX(updated_at) FROM major_stats"), executor);

        Map<String, Object> tablesResult = new LinkedHashMap<>();
        tableFutures.forEach((name, future) -> tablesResult.put(name, future.join()));
        Map<String, Object> coverage = new LinkedHashMap<>();
        coverage.put("provinces", provinces.join());
        coverage.put("years", years.join());
        coverage.put("schools", schools.join());
        coverage.put("majors", majors.join());
        coverage.put("rankingProvinces", rankingProvinces.join());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("tables", tablesResult);
        result.put("coverage", coverage);
        result.put("dedupEnabled", "true".equals(configValue("data.dedup.enabled")));
        result.put("refreshedAt", refreshedAt.join());
        result.put("cacheTtlSeconds", STATS_TTL_MS / 1000);
        putCache("stats", result);
        return result;
    }

    /**
     * 录取趋势：招生计划数、平均录取分/位次、本科批次控制线、热门院校（并发查询 + 120s 缓存）。
     */
    public Map<String, Object> trend(String province, String category) {
        if (!StringUtils.hasText(province) || !StringUtils.hasText(category)) {
            throw new BizException("请选择省份与科类");
        }
        String p = province.trim();
        String c = category.trim();
        // 新高考改革过渡省份：物理类/历史类与旧科类近似合并，保证趋势不断档
        List<String> categories = CategoryMapping.withAliases(c);
        String categoryIn = String.join(",", java.util.Collections.nCopies(categories.size(), "?"));
        Object[] categoryArgs = buildCategoryArgs(p, categories);
        String cacheKey = "trend|" + p + "|" + c;
        Map<String, Object> cached = getCache(cacheKey, TREND_TTL_MS);
        if (cached != null) {
            return cached;
        }
        CompletableFuture<List<Map<String, Object>>> planFuture = CompletableFuture.supplyAsync(
                () -> jdbc.queryForList("SELECT exam_year AS examYear, SUM(plan_count) AS planTotal "
                        + "FROM enrollment_plan WHERE province = ? AND category IN (" + categoryIn + ") "
                        + "GROUP BY exam_year", categoryArgs), executor);
        CompletableFuture<List<Map<String, Object>>> scoreFuture = CompletableFuture.supplyAsync(
                () -> jdbc.queryForList("SELECT exam_year AS examYear, ROUND(AVG(min_score)) AS avgScore, "
                        + "ROUND(AVG(min_rank)) AS avgRank, COUNT(*) AS recordCount "
                        + "FROM major_admission_score WHERE province = ? AND category IN (" + categoryIn + ") "
                        + "GROUP BY exam_year", categoryArgs), executor);
        CompletableFuture<List<Map<String, Object>>> lineFuture = CompletableFuture.supplyAsync(
                () -> jdbc.queryForList("SELECT exam_year AS examYear, MAX(control_line) AS controlLine "
                        + "FROM score_ranking WHERE province = ? AND category IN (" + categoryIn + ") "
                        + "AND batch LIKE '%本科%' AND control_line IS NOT NULL GROUP BY exam_year", categoryArgs), executor);
        CompletableFuture<Integer> latestYearFuture = CompletableFuture.supplyAsync(
                () -> jdbc.queryForObject("SELECT MAX(exam_year) FROM enrollment_plan "
                        + "WHERE province = ? AND category IN (" + categoryIn + ")", Integer.class, categoryArgs), executor);

        Map<Integer, Map<String, Object>> byYear = new TreeMap<>();
        for (Map<String, Object> row : planFuture.join()) {
            Map<String, Object> item = yearItem(byYear, row.get("examYear"));
            item.put("planTotal", row.get("planTotal"));
        }
        for (Map<String, Object> row : scoreFuture.join()) {
            Map<String, Object> item = yearItem(byYear, row.get("examYear"));
            item.put("avgScore", row.get("avgScore"));
            item.put("avgRank", row.get("avgRank"));
            item.put("recordCount", row.get("recordCount"));
        }
        for (Map<String, Object> row : lineFuture.join()) {
            Map<String, Object> item = yearItem(byYear, row.get("examYear"));
            item.put("controlLine", row.get("controlLine"));
        }
        Integer latestYear = latestYearFuture.join();
        List<Map<String, Object>> topSchools = new ArrayList<>();
        if (latestYear != null) {
            Object[] latestYearArgs = buildTopSchoolArgs(p, categories, latestYear);
            topSchools = jdbc.queryForList(
                    "SELECT school_name AS schoolName, SUM(plan_count) AS planTotal FROM enrollment_plan "
                            + "WHERE province = ? AND category IN (" + categoryIn + ") AND exam_year = ? "
                            + "GROUP BY school_name ORDER BY planTotal DESC LIMIT 10", latestYearArgs);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("province", p);
        result.put("category", c);
        result.put("categoriesUsed", categories);
        if (categories.size() > 1 && hasCategoryData(p, categories.get(1))) {
            result.put("historyMappingNote", CategoryMapping.mappingNote(c));
        }
        result.put("latestYear", latestYear);
        result.put("years", new ArrayList<>(byYear.values()));
        result.put("topSchools", topSchools);
        putCache(cacheKey, result);
        return result;
    }

    /**
     * 趋势筛选器选项：某省实际存在的科类、年份与可选省份（避免前端选到无数据组合）。
     */
    public Map<String, Object> trendOptions(String province) {
        String p = StringUtils.hasText(province) ? province.trim() : "";
        String cacheKey = "trend-options|" + p;
        Map<String, Object> cached = getCache(cacheKey, OPTIONS_TTL_MS);
        if (cached != null) {
            return cached;
        }
        List<Map<String, Object>> categories = new ArrayList<>();
        List<Map<String, Object>> years = new ArrayList<>();
        if (!p.isEmpty()) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT category AS value, COUNT(*) AS recordCount, MIN(exam_year) AS minYear, "
                            + "MAX(exam_year) AS maxYear FROM major_admission_score "
                            + "WHERE province = ? AND min_rank IS NOT NULL GROUP BY category ORDER BY category", p)) {
                categories.add(row);
            }
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT DISTINCT exam_year AS value FROM major_admission_score "
                            + "WHERE province = ? ORDER BY exam_year DESC", p)) {
                years.add(row);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("province", p);
        result.put("categories", categories);
        result.put("years", years);
        result.put("provinces", jdbc.queryForList(
                "SELECT DISTINCT province AS value FROM major_admission_score ORDER BY province"));
        putCache(cacheKey, result);
        return result;
    }

    /**
     * 重建专业聚合统计表 major_stats（数据导入/去重后使用）。
     */
    public Map<String, Object> refreshMajorStats() {
        if (!refreshingMajorStats.compareAndSet(false, true)) {
            throw new BizException("major_stats 正在重建，请稍后再试");
        }
        long start = System.currentTimeMillis();
        try {
            jdbc.execute("DROP TABLE IF EXISTS major_stats");
        jdbc.execute("CREATE TABLE major_stats ("
                + "  major_name   VARCHAR(128) NOT NULL COMMENT '专业名称',"
                + "  school_count INT UNSIGNED NOT NULL COMMENT '开设院校数（全局去重）',"
                + "  plan_total   BIGINT UNSIGNED NOT NULL COMMENT '招生计划总数',"
                + "  avg_tuition  INT UNSIGNED DEFAULT NULL COMMENT '平均学费(元/年)',"
                + "  updated_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                + "  PRIMARY KEY (major_name),"
                + "  KEY idx_school_count (school_count),"
                + "  KEY idx_plan_total (plan_total)"
                + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='专业聚合统计（派生表）'");
        int rows = jdbc.update("INSERT INTO major_stats (major_name, school_count, plan_total, avg_tuition) "
                + "SELECT major_name, COUNT(DISTINCT school_name), COALESCE(SUM(plan_count), 0), ROUND(AVG(tuition)) "
                + "FROM enrollment_plan FORCE INDEX(PRIMARY) GROUP BY major_name");
        cache.clear();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows);
        result.put("elapsedMs", System.currentTimeMillis() - start);
        result.put("refreshedAt", LocalDateTime.now());
        result.put("message", "major_stats 已重建，专业检索与无条件查询将使用最新聚合数据");
        return result;
        } finally {
            refreshingMajorStats.set(false);
        }
    }

    /**
     * 是否存在该科类的可用录取数据（用于判断映射是否真正发生）。
     */
    private boolean hasCategoryData(String province, String category) {
        try {
            Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM major_admission_score "
                    + "WHERE province = ? AND category = ? AND min_rank IS NOT NULL LIMIT 1",
                    Integer.class, province, category);
            return count != null && count > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 趋势查询参数：第一个为省份，其余为科类别名。
     */
    private Object[] buildCategoryArgs(String province, List<String> categories) {        Object[] args = new Object[categories.size() + 1];
        args[0] = province;
        for (int i = 0; i < categories.size(); i++) {
            args[i + 1] = categories.get(i);
        }
        return args;
    }

    /**
     * 趋势 TOP 院校参数：省份 + 科类别名 + 年份。
     */
    private Object[] buildTopSchoolArgs(String province, List<String> categories, int latestYear) {
        Object[] args = new Object[categories.size() + 2];
        args[0] = province;
        for (int i = 0; i < categories.size(); i++) {
            args[i + 1] = categories.get(i);
        }
        args[args.length - 1] = latestYear;
        return args;
    }

    /**
     * 数据导入状态：各表行数与刷新时间。
     */
    public Map<String, Object> importStatus() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enrollmentPlan", count("enrollment_plan"));
        result.put("schoolScore", count("school_admission_score"));
        result.put("majorScore", count("major_admission_score"));
        result.put("scoreRanking", count("score_ranking"));
        result.put("university", count("university"));
        result.put("majorStats", count("major_stats"));
        result.put("majorStatsUpdatedAt", queryOne("SELECT MAX(updated_at) FROM major_stats"));
        result.put("dedupEnabled", "true".equals(configValue("data.dedup.enabled")));
        result.put("note", "数据导入由 scripts/import_data.py 完成（arrow -> MySQL）；"
                + "招生计划数据已去重（657 万 -> 329 万），重建聚合表可调用 /api/data/admin/refresh-major-stats");
        return result;
    }

    /**
     * 全站公告（sys_config.system.notice，登录用户均可读取）。
     */
    public Map<String, Object> publicNotice() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("notice", configValue("system.notice"));
        result.put("updatedAt", LocalDateTime.now());
        return result;
    }

    /**
     * 全部系统参数。
     */
    public List<Map<String, Object>> configs() {
        return jdbc.queryForList("SELECT config_key AS configKey, config_value AS configValue, "
                + "description, updated_at AS updatedAt FROM sys_config ORDER BY config_key");
    }

    /**
     * 批量更新系统参数（只允许更新已存在的配置项）。
     */
    public List<Map<String, Object>> updateConfigs(List<Map<String, String>> items) {
        if (items == null || items.isEmpty()) {
            throw new BizException("请提供要更新的配置项");
        }
        for (Map<String, String> item : items) {
            String key = item.get("configKey");
            String value = item.get("configValue");
            if (!StringUtils.hasText(key) || value == null) {
                throw new BizException("配置项的 key/value 不能为空");
            }
            Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM sys_config WHERE config_key = ?",
                    Integer.class, key);
            if (exists == null || exists == 0) {
                throw new BizException("配置项不存在: " + key);
            }
            jdbc.update("UPDATE sys_config SET config_value = ? WHERE config_key = ?", value, key);
        }
        cache.clear();
        return configs();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> getCache(String key, long ttlMs) {
        CachedValue cached = cache.get(key);
        if (cached != null && System.currentTimeMillis() - cached.timestamp() < ttlMs) {
            return (Map<String, Object>) cached.value();
        }
        return null;
    }

    private void putCache(String key, Object value) {
        cache.put(key, new CachedValue(value, System.currentTimeMillis()));
    }

    private Map<String, Object> yearItem(Map<Integer, Map<String, Object>> byYear, Object yearValue) {
        Integer year = yearValue == null ? null : ((Number) yearValue).intValue();
        if (year == null) {
            year = 0;
        }
        return byYear.computeIfAbsent(year, y -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("examYear", y);
            item.put("planTotal", 0);
            item.put("avgScore", null);
            item.put("avgRank", null);
            item.put("recordCount", 0);
            item.put("controlLine", null);
            return item;
        });
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        return value == null ? 0 : value;
    }

    private long queryLong(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0 : value;
    }

    private Object queryOne(String sql) {
        try {
            return jdbc.queryForObject(sql, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    private String configValue(String key) {
        try {
            return jdbc.queryForObject("SELECT config_value FROM sys_config WHERE config_key = ?",
                    String.class, key);
        } catch (Exception e) {
            return null;
        }
    }
}
