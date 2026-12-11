package com.linfan.gaokao.recommend.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.common.UserContext;
import com.linfan.gaokao.recommend.dto.ItemRequest;
import com.linfan.gaokao.recommend.dto.PlanRequest;
import com.linfan.gaokao.recommend.dto.ProbabilityRequest;
import com.linfan.gaokao.recommend.dto.SortRequest;
import com.linfan.gaokao.recommend.entity.VolunteerItem;
import com.linfan.gaokao.recommend.entity.VolunteerPlan;
import com.linfan.gaokao.recommend.mapper.ParentBindingMapper;
import com.linfan.gaokao.recommend.mapper.VolunteerItemMapper;
import com.linfan.gaokao.recommend.mapper.VolunteerPlanMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 志愿模拟填报服务（模块6）。
 *
 * 方案与志愿项均按当前登录用户隔离；家长可创建/编辑自己的草稿方案，
 * 但只有考生可以确认提交（status=CONFIRMED）。每个志愿项在增改/重算时
 * 调用概率内核（模块7）写入录取概率与冲稳保分档。
 */
@Service
public class VolunteerPlanService {

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_CONFIRMED = "CONFIRMED";
    /** 分享码字符集，去掉 0/O/1/I 等易混淆字符 */
    private static final String SHARE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom SHARE_RANDOM = new SecureRandom();
    private static final int SHARE_VALID_DAYS = 30;

    private final VolunteerPlanMapper planMapper;
    private final VolunteerItemMapper itemMapper;
    private final ProbabilityService probabilityService;
    private final RankConverter rankConverter;
    private final ParentBindingMapper parentBindingMapper;
    private final PlanPdfService planPdfService;

    public VolunteerPlanService(VolunteerPlanMapper planMapper, VolunteerItemMapper itemMapper,
                                ProbabilityService probabilityService, RankConverter rankConverter,
                                ParentBindingMapper parentBindingMapper,
                                PlanPdfService planPdfService) {
        this.planMapper = planMapper;
        this.itemMapper = itemMapper;
        this.probabilityService = probabilityService;
        this.rankConverter = rankConverter;
        this.parentBindingMapper = parentBindingMapper;
        this.planPdfService = planPdfService;
    }

    /* ===================== 方案 ===================== */

    public List<Map<String, Object>> list() {
        Long userId = currentUserId();
        List<VolunteerPlan> plans = planMapper.selectList(new LambdaQueryWrapper<VolunteerPlan>()
                .eq(VolunteerPlan::getUserId, userId)
                .orderByDesc(VolunteerPlan::getUpdatedAt));
        List<Map<String, Object>> result = new ArrayList<>();
        if (plans.isEmpty()) {
            return result;
        }
        List<Long> planIds = plans.stream().map(VolunteerPlan::getId).collect(Collectors.toList());
        List<VolunteerItem> allItems = itemMapper.selectList(new LambdaQueryWrapper<VolunteerItem>()
                .in(VolunteerItem::getPlanId, planIds));
        Map<Long, List<VolunteerItem>> grouped = allItems.stream()
                .collect(Collectors.groupingBy(VolunteerItem::getPlanId));
        for (VolunteerPlan plan : plans) {
            List<VolunteerItem> items = grouped.getOrDefault(plan.getId(), new ArrayList<>());
            Map<String, Object> map = planBasicMap(plan);
            Map<String, Object> gradient = gradient(items);
            map.put("itemCount", items.size());
            map.put("chongCount", gradient.get("chong"));
            map.put("wenCount", gradient.get("wen"));
            map.put("baoCount", gradient.get("bao"));
            map.put("riskLevel", gradient.get("riskLevel"));
            result.add(map);
        }
        return result;
    }

    public Map<String, Object> detail(Long planId) {
        return buildDetail(ownPlan(planId));
    }

    private Map<String, Object> buildDetail(VolunteerPlan plan) {
        List<VolunteerItem> items = listItems(plan.getId());
        Map<String, Object> map = planBasicMap(plan);
        map.put("items", items);
        map.put("gradient", gradient(items));
        return map;
    }

    public Map<String, Object> create(PlanRequest request) {
        if (request == null || !StringUtils.hasText(request.getName())) {
            throw new BizException("方案名称不能为空");
        }
        VolunteerPlan plan = new VolunteerPlan();
        plan.setUserId(currentUserId());
        plan.setName(request.getName().trim());
        plan.setProvince(trim(request.getProvince()));
        plan.setExamYear(request.getExamYear());
        plan.setCategory(trim(request.getCategory()));
        plan.setScore(request.getScore());
        plan.setRankNo(request.getRankNo());
        plan.setStatus(STATUS_DRAFT);
        plan.setRemark(trim(request.getRemark()));
        normalizeScoreRank(plan);
        planMapper.insert(plan);
        return detail(plan.getId());
    }

    public Map<String, Object> update(Long planId, PlanRequest request) {
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        if (request == null) {
            throw new BizException("参数不能为空");
        }
        if (request.getName() != null) {
            if (!StringUtils.hasText(request.getName())) {
                throw new BizException("方案名称不能为空");
            }
            plan.setName(request.getName().trim());
        }
        if (request.getProvince() != null) {
            plan.setProvince(trim(request.getProvince()));
        }
        if (request.getExamYear() != null) {
            plan.setExamYear(request.getExamYear());
        }
        if (request.getCategory() != null) {
            plan.setCategory(trim(request.getCategory()));
        }
        if (request.getScore() != null) {
            plan.setScore(request.getScore());
        }
        if (request.getRankNo() != null) {
            plan.setRankNo(request.getRankNo());
        }
        if (request.getRemark() != null) {
            plan.setRemark(trim(request.getRemark()));
        }
        normalizeScoreRank(plan);
        planMapper.updateById(plan);
        // 考生分数/省份等变化后，重新评估全部志愿
        recomputeItems(plan);
        return detail(planId);
    }

    public void delete(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        if (STATUS_CONFIRMED.equals(plan.getStatus())) {
            throw new BizException("已确认的方案不可删除");
        }
        itemMapper.delete(new LambdaQueryWrapper<VolunteerItem>().eq(VolunteerItem::getPlanId, planId));
        planMapper.deleteById(planId);
    }

    /**
     * 考生确认提交正式志愿方案（家长无此权限）。
     */
    public Map<String, Object> submit(Long planId) {
        if (!Constants.ROLE_STUDENT.equals(UserContext.getRole())) {
            throw new BizException("只有考生可以确认提交正式志愿方案");
        }
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        if (listItems(planId).isEmpty()) {
            throw new BizException("请先添加志愿项后再确认提交");
        }
        plan.setStatus(STATUS_CONFIRMED);
        planMapper.updateById(plan);
        return detail(planId);
    }

    /* ===================== 志愿项 ===================== */

    public Map<String, Object> createItem(Long planId, ItemRequest request) {
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        if (normalizeScoreRank(plan)) {
            planMapper.updateById(plan);
            // 分数/位次被校正后，既有志愿的概率也要按新口径重算，避免同一方案内口径分裂
            recomputeItems(plan);
        }
        VolunteerItem item = new VolunteerItem();
        item.setPlanId(planId);
        fillItem(item, request);
        if (isDuplicateItem(planId, item, null)) {
            throw new BizException("该院校专业已在志愿表中，请勿重复添加");
        }
        item.setSortOrder(nextSortOrder(planId));
        evaluate(plan, item);
        itemMapper.insert(item);
        return detail(planId);
    }

    public Map<String, Object> updateItem(Long planId, Long itemId, ItemRequest request) {
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        if (normalizeScoreRank(plan)) {
            planMapper.updateById(plan);
            recomputeItems(plan);
        }
        VolunteerItem item = itemMapper.selectById(itemId);
        if (item == null || !planId.equals(item.getPlanId())) {
            throw new BizException("志愿项不存在");
        }
        fillItem(item, request);
        if (isDuplicateItem(planId, item, itemId)) {
            throw new BizException("该院校专业已在志愿表中，请勿重复添加");
        }
        evaluate(plan, item);
        itemMapper.updateById(item);
        return detail(planId);
    }

    public Map<String, Object> deleteItem(Long planId, Long itemId) {
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        VolunteerItem item = itemMapper.selectById(itemId);
        if (item == null || !planId.equals(item.getPlanId())) {
            throw new BizException("志愿项不存在");
        }
        itemMapper.deleteById(itemId);
        normalizeSort(planId);
        return detail(planId);
    }

    /**
     * 调整志愿顺序（前端拖拽排序后提交完整 id 顺序）。
     */
    public Map<String, Object> reorder(Long planId, SortRequest request) {
        VolunteerPlan plan = ownPlan(planId);
        ensureEditable(plan);
        List<VolunteerItem> items = listItems(planId);
        List<Long> itemIds = request == null ? null : request.getItemIds();
        if (itemIds == null || itemIds.size() != items.size()) {
            throw new BizException("志愿顺序参数不完整");
        }
        Set<Long> current = items.stream().map(VolunteerItem::getId).collect(Collectors.toSet());
        if (!current.equals(new HashSet<>(itemIds)) || new HashSet<>(itemIds).size() != itemIds.size()) {
            throw new BizException("志愿顺序参数与方案不匹配");
        }
        Map<Long, VolunteerItem> byId = items.stream()
                .collect(Collectors.toMap(VolunteerItem::getId, i -> i));
        int order = 1;
        for (Long id : itemIds) {
            VolunteerItem item = byId.get(id);
            item.setSortOrder(order++);
            itemMapper.updateById(item);
        }
        return detail(planId);
    }

    /**
     * 重新评估方案内全部志愿的录取概率（分数/位次变化后调用）。
     */
    public Map<String, Object> recompute(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        if (normalizeScoreRank(plan)) {
            planMapper.updateById(plan);
        }
        recomputeItems(plan);
        return detail(planId);
    }

    /**
     * 方案分数与位次必须同源：分数优先时按当年一分一段换算位次，只有位次时反推分数。
     * 避免用户改了分数但位次仍保留旧值，导致加志愿时概率按旧位次计算而“失真”。
     */
    private boolean normalizeScoreRank(VolunteerPlan plan) {
        if (plan == null || !StringUtils.hasText(plan.getProvince())
                || !StringUtils.hasText(plan.getCategory()) || plan.getExamYear() == null) {
            return false;
        }
        if (plan.getScore() != null) {
            Integer rank = rankConverter.rankByScore(plan.getProvince(), plan.getExamYear(),
                    plan.getCategory(), plan.getScore());
            if (rank != null && !rank.equals(plan.getRankNo())) {
                plan.setRankNo(rank);
                return true;
            }
        } else if (plan.getRankNo() != null) {
            Integer score = rankConverter.scoreValueByRank(plan.getProvince(), plan.getExamYear(),
                    plan.getCategory(), plan.getRankNo());
            if (score != null && !score.equals(plan.getScore())) {
                plan.setScore(score);
                return true;
            }
        }
        return false;
    }

    /**
     * 方案只读分享信息（仅方案所有者可查看/生成/取消）。
     */
    public Map<String, Object> shareInfo(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        return shareMap(plan);
    }

    /**
     * 生成（或复用）方案只读分享码。分享内容只包含方案基本信息、志愿项与概率，不包含账号/联系方式。
     */
    public Map<String, Object> createShare(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        boolean expired = isShareExpired(plan);
        if (!StringUtils.hasText(plan.getShareCode()) || expired) {
            plan.setShareCode(generateUniqueShareCode());
            plan.setShareCreatedAt(LocalDateTime.now());
            planMapper.updateById(plan);
        }
        return shareMap(plan);
    }

    /**
     * 取消分享：分享码立即失效。
     */
    public void revokeShare(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        // MyBatis-Plus updateById 默认忽略 null 字段，这里用 UpdateWrapper 显式置空
        planMapper.update(null, new LambdaUpdateWrapper<VolunteerPlan>()
                .eq(VolunteerPlan::getId, plan.getId())
                .set(VolunteerPlan::getShareCode, null)
                .set(VolunteerPlan::getShareCreatedAt, null));
    }

    /**
     * 公开的只读方案视图（无需登录，凭分享码访问）。
     * 不返回所属用户、手机号等隐私信息。
     */
    public Map<String, Object> sharedPlan(String shareCode) {
        if (!StringUtils.hasText(shareCode)) {
            throw new BizException("分享码不能为空");
        }
        VolunteerPlan plan = planMapper.selectOne(new LambdaQueryWrapper<VolunteerPlan>()
                .eq(VolunteerPlan::getShareCode, shareCode.trim()));
        if (plan == null) {
            throw new BizException("分享码无效或分享已取消");
        }
        if (isShareExpired(plan)) {
            throw new BizException("分享码已过期，请让方案所有者重新生成");
        }
        Map<String, Object> assessment = buildAssessment(plan);
        assessment.put("shared", true);
        assessment.put("readOnly", true);
        assessment.put("shareCode", plan.getShareCode());
        assessment.put("sharedAt", plan.getShareCreatedAt());
        assessment.put("expiresAt", shareExpireAt(plan));
        assessment.put("note", "该页面为方案只读分享，数据仅供志愿填报参考");
        return assessment;
    }

    /**
     * 导出方案为 PDF（后端 PDFBox 生成，使用中文字体嵌入）。
     */
    public byte[] exportPdf(Long planId) {
        VolunteerPlan plan = ownPlan(planId);
        return planPdfService.export(plan, listItems(planId), buildAssessment(plan));
    }

    /**
     * 家长导出已绑定考生方案 PDF（只读）。
     */
    public byte[] studentPlanExportPdf(Long studentUserId, Long planId) {
        VolunteerPlan plan = requireBoundStudentPlan(studentUserId, planId);
        return planPdfService.export(plan, listItems(planId), buildAssessment(plan));
    }

    /**
     * 复制方案（含全部志愿项，生成一个新的草稿）；已确认方案也可复制用于调整。
     */
    public Map<String, Object> duplicate(Long planId) {
        VolunteerPlan source = ownPlan(planId);
        VolunteerPlan copy = new VolunteerPlan();
        copy.setUserId(currentUserId());
        String name = source.getName() + "（副本）";
        copy.setName(name.length() > 64 ? name.substring(0, 64) : name);
        copy.setProvince(source.getProvince());
        copy.setExamYear(source.getExamYear());
        copy.setCategory(source.getCategory());
        copy.setScore(source.getScore());
        copy.setRankNo(source.getRankNo());
        copy.setStatus(STATUS_DRAFT);
        copy.setRemark(source.getRemark());
        planMapper.insert(copy);
        List<VolunteerItem> items = listItems(planId);
        for (VolunteerItem sourceItem : items) {
            VolunteerItem item = new VolunteerItem();
            item.setPlanId(copy.getId());
            item.setSortOrder(sourceItem.getSortOrder());
            item.setSchoolName(sourceItem.getSchoolName());
            item.setSchoolCode(sourceItem.getSchoolCode());
            item.setMajorName(sourceItem.getMajorName());
            item.setMajorGroup(sourceItem.getMajorGroup());
            item.setBatch(sourceItem.getBatch());
            item.setSubjectRequirement(sourceItem.getSubjectRequirement());
            item.setProbability(sourceItem.getProbability());
            item.setBucket(sourceItem.getBucket());
            item.setPredictedRank(sourceItem.getPredictedRank());
            item.setRemark(sourceItem.getRemark());
            itemMapper.insert(item);
        }
        return detail(copy.getId());
    }

    private Map<String, Object> shareMap(VolunteerPlan plan) {
        Map<String, Object> map = new LinkedHashMap<>();
        boolean expired = isShareExpired(plan);
        map.put("planId", plan.getId());
        map.put("planName", plan.getName());
        map.put("shareCode", plan.getShareCode());
        map.put("sharedAt", plan.getShareCreatedAt());
        map.put("expiresAt", shareExpireAt(plan));
        map.put("expired", expired);
        map.put("shareUrl", StringUtils.hasText(plan.getShareCode()) && !expired
                ? "/share/" + plan.getShareCode() : null);
        map.put("note", !StringUtils.hasText(plan.getShareCode())
                ? "尚未分享"
                : expired ? "分享已过期，请重新生成分享码" : "任何拿到分享码的人都可以只读查看该方案，有效期 " + SHARE_VALID_DAYS + " 天");
        return map;
    }

    private LocalDateTime shareExpireAt(VolunteerPlan plan) {
        return plan.getShareCreatedAt() == null ? null : plan.getShareCreatedAt().plusDays(SHARE_VALID_DAYS);
    }

    private boolean isShareExpired(VolunteerPlan plan) {
        return StringUtils.hasText(plan.getShareCode())
                && (plan.getShareCreatedAt() == null
                || plan.getShareCreatedAt().plusDays(SHARE_VALID_DAYS).isBefore(LocalDateTime.now()));
    }

    private String generateUniqueShareCode() {
        for (int attempt = 0; attempt < 20; attempt++) {
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 8; i++) {
                sb.append(SHARE_CHARS.charAt(SHARE_RANDOM.nextInt(SHARE_CHARS.length())));
            }
            String code = sb.toString();
            Long count = planMapper.selectCount(new LambdaQueryWrapper<VolunteerPlan>()
                    .eq(VolunteerPlan::getShareCode, code));
            if (count == null || count == 0) {
                return code;
            }
        }
        throw new BizException("分享码生成失败，请重试");
    }

    /* ===================== 内部方法 ===================== */

    private void recomputeItems(VolunteerPlan plan) {
        List<VolunteerItem> items = listItems(plan.getId());
        for (VolunteerItem item : items) {
            evaluate(plan, item);
            itemMapper.updateById(item);
        }
    }

    /**
     * 调用概率内核，填充志愿项的录取概率/分档/预测门槛位次。
     * 信息不足（缺专业名、方案未填分数位次、历史数据不足）时保持为空，不阻塞填报流程。
     */
    private void evaluate(VolunteerPlan plan, VolunteerItem item) {
        item.setProbability(null);
        item.setBucket(null);
        item.setPredictedRank(null);
        if (!StringUtils.hasText(item.getMajorName()) || !StringUtils.hasText(plan.getProvince())
                || !StringUtils.hasText(plan.getCategory()) || plan.getExamYear() == null
                || (plan.getScore() == null && plan.getRankNo() == null)) {
            return;
        }
        ProbabilityRequest request = new ProbabilityRequest();
        request.setProvince(plan.getProvince());
        request.setCategory(plan.getCategory());
        request.setExamYear(plan.getExamYear());
        request.setScore(plan.getScore());
        request.setRank(plan.getRankNo());
        request.setSchoolName(item.getSchoolName());
        request.setMajorName(item.getMajorName());
        try {
            Map<String, Object> result = probabilityService.evaluate(request);
            if (Boolean.TRUE.equals(result.get("available"))) {
                Object probability = result.get("probability");
                if (probability instanceof Number) {
                    item.setProbability(BigDecimal.valueOf(((Number) probability).doubleValue())
                            .setScale(4, RoundingMode.HALF_UP));
                }
                item.setBucket((String) result.get("bucket"));
                Object predictedRank = result.get("predictedRank");
                if (predictedRank instanceof Number) {
                    item.setPredictedRank(((Number) predictedRank).intValue());
                }
            }
        } catch (BizException ignored) {
            // 历史数据不足等情况：保留空概率，不阻塞志愿填报
        }
    }

    private void fillItem(VolunteerItem item, ItemRequest request) {
        if (request == null || !StringUtils.hasText(request.getSchoolName())) {
            throw new BizException("院校名称不能为空");
        }
        item.setSchoolName(request.getSchoolName().trim());
        item.setSchoolCode(trim(request.getSchoolCode()));
        item.setMajorName(trim(request.getMajorName()));
        item.setMajorGroup(trim(request.getMajorGroup()));
        item.setBatch(trim(request.getBatch()));
        item.setSubjectRequirement(trim(request.getSubjectRequirement()));
        item.setRemark(trim(request.getRemark()));
    }

    /** 同一院校+专业+专业组+批次视为重复志愿；不同专业组仍允许保留。 */
    private boolean isDuplicateItem(Long planId, VolunteerItem item, Long excludeItemId) {
        for (VolunteerItem existing : listItems(planId)) {
            if (excludeItemId != null && excludeItemId.equals(existing.getId())) {
                continue;
            }
            if (same(existing.getSchoolName(), item.getSchoolName())
                    && same(existing.getMajorName(), item.getMajorName())
                    && same(existing.getMajorGroup(), item.getMajorGroup())
                    && same(existing.getBatch(), item.getBatch())) {
                return true;
            }
        }
        return false;
    }

    private boolean same(String left, String right) {
        String a = left == null ? "" : left.trim();
        String b = right == null ? "" : right.trim();
        return a.equals(b);
    }

    private Map<String, Object> gradient(List<VolunteerItem> items) {
        int chong = 0;
        int wen = 0;
        int bao = 0;
        int unknown = 0;
        int firstBaoIndex = -1;
        int lastChongIndex = -1;
        for (int i = 0; i < items.size(); i++) {
            String bucket = items.get(i).getBucket();
            if ("冲".equals(bucket)) {
                chong++;
                lastChongIndex = i;
            } else if ("稳".equals(bucket)) {
                wen++;
            } else if ("保".equals(bucket)) {
                bao++;
                if (firstBaoIndex < 0) {
                    firstBaoIndex = i;
                }
            } else {
                unknown++;
            }
        }
        int total = items.size();
        Map<String, Object> gradient = new LinkedHashMap<>();
        gradient.put("total", total);
        gradient.put("chong", chong);
        gradient.put("wen", wen);
        gradient.put("bao", bao);
        gradient.put("unknown", unknown);
        String riskLevel;
        List<String> tips = new ArrayList<>();
        if (total == 0) {
            riskLevel = "空方案";
            tips.add("请先添加志愿项，系统会自动评估每项的录取概率");
        } else if (bao == 0) {
            riskLevel = "高风险";
            tips.add("当前方案没有“保”档志愿，存在滑档风险，建议至少保留 1~2 个保底志愿");
        } else if (wen == 0) {
            riskLevel = "偏高";
            tips.add("当前方案缺少“稳”档志愿，建议补充 2~3 个与自身位次匹配的志愿");
        } else if (chong * 1.0 / total > 0.5) {
            riskLevel = "偏激进";
            tips.add("“冲”档志愿占比超过一半，建议压缩到 1/3 左右，增加稳、保志愿");
        } else if (bao < Math.max(1, total / 5)) {
            riskLevel = "保底不足";
            tips.add("“保”档志愿数量偏少，建议适当增加保底院校");
        } else {
            riskLevel = "均衡";
        }
        if (total > 0 && firstBaoIndex >= 0 && lastChongIndex > firstBaoIndex) {
            tips.add("志愿顺序建议按“冲 → 稳 → 保”梯度排列，保底志愿尽量靠后");
        }
        if (total > 0 && total < 6) {
            tips.add("建议志愿数量不少于 6 个，以覆盖不同分数段的院校");
        }
        gradient.put("riskLevel", riskLevel);
        gradient.put("tips", tips);
        return gradient;
    }

    /**
     * 方案整体风险评估（模块7 界面 / 模块9）。
     *
     * 除冲稳保统计外，额外给出：
     *  - 平均录取概率；
     *  - “至少被一个志愿录取”的近似概率（假设各志愿独立，1 - Π(1-p_i)，仅作参考）；
     *  - 志愿顺序是否符合“冲→稳→保”梯度；
     *  - 风险等级与优化建议。
     */
    public Map<String, Object> assessment(Long planId) {
        return buildAssessment(ownPlan(planId));
    }

    private Map<String, Object> buildAssessment(VolunteerPlan plan) {
        List<VolunteerItem> items = listItems(plan.getId());
        Map<String, Object> gradient = gradient(items);
        int evaluated = 0;
        double sum = 0;
        double min = 1;
        double max = 0;
        double noneAdmit = 1.0;
        for (VolunteerItem item : items) {
            if (item.getProbability() == null) {
                continue;
            }
            double p = item.getProbability().doubleValue();
            evaluated++;
            sum += p;
            min = Math.min(min, p);
            max = Math.max(max, p);
            noneAdmit *= (1 - p);
        }
        double avg = evaluated == 0 ? 0 : sum / evaluated;
        double atLeastOne = evaluated == 0 ? 0 : 1 - noneAdmit;
        boolean orderOk = orderFollowsGradient(items);

        Map<String, Object> probabilities = new LinkedHashMap<>();
        probabilities.put("evaluated", evaluated);
        probabilities.put("unevaluated", items.size() - evaluated);
        probabilities.put("average", Math.round(avg * 1000) / 1000.0);
        probabilities.put("min", evaluated == 0 ? null : Math.round(min * 1000) / 1000.0);
        probabilities.put("max", evaluated == 0 ? null : Math.round(max * 1000) / 1000.0);
        probabilities.put("atLeastOneAdmitted", Math.round(atLeastOne * 1000) / 1000.0);
        probabilities.put("atLeastOneAdmittedPercent", Math.round(atLeastOne * 1000) / 10.0);
        probabilities.put("note", "“至少一个录取”按各志愿独立近似计算，实际志愿间存在相关性，仅供参考");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("planId", plan.getId());
        result.put("name", plan.getName());
        result.put("province", plan.getProvince());
        result.put("examYear", plan.getExamYear());
        result.put("category", plan.getCategory());
        result.put("score", plan.getScore());
        result.put("rankNo", plan.getRankNo());
        result.put("status", plan.getStatus());
        result.put("itemCount", items.size());
        result.put("probabilities", probabilities);
        result.put("gradient", gradient);
        result.put("orderOk", orderOk);
        result.put("riskLevel", gradient.get("riskLevel"));
        result.put("items", items);
        return result;
    }

    /**
     * 多方案横向对比（一次最多 6 套）。
     */
    public Map<String, Object> compare(List<Long> planIds) {
        if (planIds == null || planIds.isEmpty()) {
            throw new BizException("请选择要对比的方案");
        }
        if (planIds.size() > 6) {
            throw new BizException("一次最多对比 6 套方案");
        }
        List<Map<String, Object>> list = new ArrayList<>();
        for (Long planId : planIds) {
            Map<String, Object> assessment = assessment(planId);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("planId", assessment.get("planId"));
            summary.put("name", assessment.get("name"));
            summary.put("status", assessment.get("status"));
            summary.put("province", assessment.get("province"));
            summary.put("examYear", assessment.get("examYear"));
            summary.put("category", assessment.get("category"));
            summary.put("score", assessment.get("score"));
            summary.put("rankNo", assessment.get("rankNo"));
            summary.put("itemCount", assessment.get("itemCount"));
            summary.put("gradient", assessment.get("gradient"));
            summary.put("probabilities", assessment.get("probabilities"));
            summary.put("orderOk", assessment.get("orderOk"));
            summary.put("riskLevel", assessment.get("riskLevel"));
            list.add(summary);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("plans", list);
        result.put("note", "对比基于各方案最近一次评估结果；修改分数/志愿后请重新评估");
        return result;
    }

    /**
     * 导出方案为 CSV（UTF-8 BOM，Excel 可直接打开；PDF 由前端浏览器打印功能生成）。
     */
    public String exportCsv(Long planId) {
        return buildCsv(ownPlan(planId));
    }

    private String buildCsv(VolunteerPlan plan) {
        List<VolunteerItem> items = listItems(plan.getId());
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("序号,院校名称,院校代码,专业名称,专业组,批次,选科要求,录取概率,冲稳保,预测门槛位次,备注\r\n");
        for (VolunteerItem item : items) {
            sb.append(item.getSortOrder() == null ? "" : item.getSortOrder()).append(',');
            sb.append(csv(item.getSchoolName())).append(',');
            sb.append(csv(item.getSchoolCode())).append(',');
            sb.append(csv(item.getMajorName())).append(',');
            sb.append(csv(item.getMajorGroup())).append(',');
            sb.append(csv(item.getBatch())).append(',');
            sb.append(csv(item.getSubjectRequirement())).append(',');
            sb.append(item.getProbability() == null ? ""
                    : item.getProbability().multiply(BigDecimal.valueOf(100)).setScale(1, RoundingMode.HALF_UP) + "%").append(',');
            sb.append(csv(item.getBucket())).append(',');
            sb.append(item.getPredictedRank() == null ? "" : item.getPredictedRank()).append(',');
            sb.append(csv(item.getRemark())).append("\r\n");
        }
        return sb.toString();
    }

    /* ===================== 家长只读查看考生方案（模块9） ===================== */

    /**
     * 家长已绑定的考生列表。
     */
    public List<Map<String, Object>> children() {
        Long userId = currentUserId();
        if (!Constants.ROLE_PARENT.equals(UserContext.getRole())) {
            throw new BizException("仅家长账号可查看绑定的考生");
        }
        return parentBindingMapper.selectChildren(userId);
    }

    /**
     * 家长只读查看某个已绑定考生的方案列表。
     */
    public List<Map<String, Object>> studentPlans(Long studentUserId) {
        requireBoundStudent(studentUserId);
        List<VolunteerPlan> plans = planMapper.selectList(new LambdaQueryWrapper<VolunteerPlan>()
                .eq(VolunteerPlan::getUserId, studentUserId)
                .orderByDesc(VolunteerPlan::getUpdatedAt));
        List<Map<String, Object>> result = new ArrayList<>();
        if (plans.isEmpty()) {
            return result;
        }
        List<Long> planIds = plans.stream().map(VolunteerPlan::getId).collect(Collectors.toList());
        List<VolunteerItem> allItems = itemMapper.selectList(new LambdaQueryWrapper<VolunteerItem>()
                .in(VolunteerItem::getPlanId, planIds));
        Map<Long, List<VolunteerItem>> grouped = allItems.stream()
                .collect(Collectors.groupingBy(VolunteerItem::getPlanId));
        for (VolunteerPlan plan : plans) {
            result.add(planSummary(plan, grouped.getOrDefault(plan.getId(), new ArrayList<>())));
        }
        return result;
    }

    /**
     * 家长只读查看考生方案详情。
     */
    public Map<String, Object> studentPlanDetail(Long studentUserId, Long planId) {
        return buildDetail(requireBoundStudentPlan(studentUserId, planId));
    }

    /**
     * 家长只读查看考生方案评估。
     */
    public Map<String, Object> studentPlanAssessment(Long studentUserId, Long planId) {
        Map<String, Object> assessment = buildAssessment(requireBoundStudentPlan(studentUserId, planId));
        assessment.put("readOnly", true);
        return assessment;
    }

    /**
     * 家长导出考生方案 CSV（只读）。
     */
    public String studentPlanExportCsv(Long studentUserId, Long planId) {
        return buildCsv(requireBoundStudentPlan(studentUserId, planId));
    }

    private VolunteerPlan requireBoundStudentPlan(Long studentUserId, Long planId) {
        requireBoundStudent(studentUserId);
        VolunteerPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new BizException("方案不存在");
        }
        if (!studentUserId.equals(plan.getUserId())) {
            throw new BizException("该方案不属于已绑定的考生");
        }
        return plan;
    }

    private void requireBoundStudent(Long studentUserId) {
        if (studentUserId == null) {
            throw new BizException("请选择考生");
        }
        if (!Constants.ROLE_PARENT.equals(UserContext.getRole())) {
            throw new BizException("仅家长账号可查看绑定考生的方案");
        }
        int count = parentBindingMapper.countBinding(currentUserId(), studentUserId);
        if (count == 0) {
            throw new BizException("无权查看该考生方案（未绑定或已解绑）");
        }
    }

    private Map<String, Object> planSummary(VolunteerPlan plan, List<VolunteerItem> items) {
        Map<String, Object> map = planBasicMap(plan);
        Map<String, Object> gradient = gradient(items);
        map.put("itemCount", items.size());
        map.put("chongCount", gradient.get("chong"));
        map.put("wenCount", gradient.get("wen"));
        map.put("baoCount", gradient.get("bao"));
        map.put("riskLevel", gradient.get("riskLevel"));
        map.put("readOnly", true);
        return map;
    }

    private boolean orderFollowsGradient(List<VolunteerItem> items) {
        int last = -1;
        for (VolunteerItem item : items) {
            int rank = bucketOrder(item.getBucket());
            if (rank < 0) {
                continue;
            }
            if (rank < last) {
                return false;
            }
            last = rank;
        }
        return true;
    }

    private int bucketOrder(String bucket) {
        if ("冲".equals(bucket)) {
            return 0;
        }
        if ("稳".equals(bucket)) {
            return 1;
        }
        if ("保".equals(bucket)) {
            return 2;
        }
        return -1;
    }

    private String csv(String value) {
        if (value == null) {
            return "";
        }
        String v = value.replace("\r", " ").replace("\n", " ").replace("\"", "\"\"");
        if (v.contains(",") || v.contains("\"")) {
            return "\"" + v + "\"";
        }
        return v;
    }

    private List<VolunteerItem> listItems(Long planId) {
        return itemMapper.selectList(new LambdaQueryWrapper<VolunteerItem>()
                .eq(VolunteerItem::getPlanId, planId)
                .orderByAsc(VolunteerItem::getSortOrder)
                .orderByAsc(VolunteerItem::getId));
    }

    private int nextSortOrder(Long planId) {
        List<VolunteerItem> items = listItems(planId);
        int max = 0;
        for (VolunteerItem item : items) {
            if (item.getSortOrder() != null && item.getSortOrder() > max) {
                max = item.getSortOrder();
            }
        }
        return max + 1;
    }

    private void normalizeSort(Long planId) {
        List<VolunteerItem> items = listItems(planId);
        int order = 1;
        for (VolunteerItem item : items) {
            if (item.getSortOrder() == null || item.getSortOrder() != order) {
                item.setSortOrder(order);
                itemMapper.updateById(item);
            }
            order++;
        }
    }

    private VolunteerPlan ownPlan(Long planId) {
        VolunteerPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw new BizException("方案不存在");
        }
        if (!currentUserId().equals(plan.getUserId())) {
            throw new BizException("无权访问该方案");
        }
        return plan;
    }

    private void ensureEditable(VolunteerPlan plan) {
        if (STATUS_CONFIRMED.equals(plan.getStatus())) {
            throw new BizException("方案已确认提交，不可修改");
        }
    }

    private Long currentUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException("请先登录");
        }
        return userId;
    }

    private Map<String, Object> planBasicMap(VolunteerPlan plan) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", plan.getId());
        map.put("name", plan.getName());
        map.put("province", plan.getProvince());
        map.put("examYear", plan.getExamYear());
        map.put("category", plan.getCategory());
        map.put("score", plan.getScore());
        map.put("rankNo", plan.getRankNo());
        map.put("status", plan.getStatus());
        map.put("remark", plan.getRemark());
        map.put("shareCode", plan.getShareCode());
        map.put("shareCreatedAt", plan.getShareCreatedAt());
        map.put("createdAt", plan.getCreatedAt());
        map.put("updatedAt", plan.getUpdatedAt());
        return map;
    }

    private String trim(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }
}
