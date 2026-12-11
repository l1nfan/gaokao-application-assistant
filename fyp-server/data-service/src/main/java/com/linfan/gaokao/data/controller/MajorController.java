package com.linfan.gaokao.data.controller;

import com.linfan.gaokao.common.PageResult;
import com.linfan.gaokao.common.PageUtil;
import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.data.dto.OptionVO;
import com.linfan.gaokao.data.service.MajorService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 专业查询接口（模块4）。
 */
@RestController
@RequestMapping("/api/data/major")
public class MajorController {

    private final MajorService majorService;

    public MajorController(MajorService majorService) {
        this.majorService = majorService;
    }

    /**
     * 专业分页检索（聚合：专业名 + 开设院校数 + 招生计划数）。
     */
    @GetMapping("/page")
    public Result<PageResult<Map<String, Object>>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) Integer examYear,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String batch,
            @RequestParam(required = false) String subjectRequirement,
            @RequestParam(required = false, defaultValue = "schoolCount") String sortBy,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(majorService.page(keyword, province, examYear, category, batch,
                subjectRequirement, sortBy, PageUtil.page(page), PageUtil.size(size)));
    }

    /**
     * 某个专业在各院校的招生明细。
     */
    @GetMapping("/plans")
    public Result<PageResult<Map<String, Object>>> plans(
            @RequestParam String majorName,
            @RequestParam(required = false) String province,
            @RequestParam(required = false) Integer examYear,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String batch,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(majorService.plans(majorName, province, examYear, category, batch,
                PageUtil.page(page), PageUtil.size(size)));
    }

    /**
     * 专业检索筛选器选项（随省份/年份动态变化）。
     */
    @GetMapping("/filters")
    public Result<Map<String, List<OptionVO>>> filters(
            @RequestParam(required = false) String province,
            @RequestParam(required = false) Integer examYear) {
        return Result.ok(majorService.filterOptions(province, examYear));
    }
}
