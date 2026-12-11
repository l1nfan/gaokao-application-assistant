package com.linfan.gaokao.recommend.controller;

import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.recommend.service.VolunteerPlanService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 方案只读分享接口（无需登录，凭分享码访问；网关白名单放行）。
 */
@RestController
@RequestMapping("/api/recommend/share")
public class ShareController {

    private final VolunteerPlanService volunteerPlanService;

    public ShareController(VolunteerPlanService volunteerPlanService) {
        this.volunteerPlanService = volunteerPlanService;
    }

    /**
     * 凭分享码查看方案（只读，不含账号隐私信息）。
     */
    @GetMapping("/{code}")
    public Result<Map<String, Object>> sharedPlan(@PathVariable("code") String code) {
        return Result.ok(volunteerPlanService.sharedPlan(code));
    }
}
