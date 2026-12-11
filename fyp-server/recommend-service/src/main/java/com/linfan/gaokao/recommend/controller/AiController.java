package com.linfan.gaokao.recommend.controller;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.common.UserContext;
import com.linfan.gaokao.recommend.ai.AiService;
import com.linfan.gaokao.recommend.dto.AiIntentRequest;
import com.linfan.gaokao.recommend.dto.RecommendRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * AI 志愿助手接口：嵌入推荐页和方案评估页，不新增独立页面。
 *
 * - status：前端判断是否配置了 DeepSeek，未配置时隐藏入口；
 * - intent：自然语言 → 表单条件（不生成院校/概率）；
 * - explain：基于真实推荐结果做解读；
 * - plan-audit：基于真实方案评估做体检（需登录，方案归属在 Service 层校验）。
 */
@RestController
@RequestMapping("/api/recommend/ai")
public class AiController {

    private final AiService aiService;

    public AiController(AiService aiService) {
        this.aiService = aiService;
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.ok(aiService.status());
    }

    @PostMapping("/intent")
    public Result<Map<String, Object>> intent(@RequestBody AiIntentRequest request) {
        return Result.ok(aiService.parseIntent(request));
    }

    @PostMapping("/explain")
    public Result<Map<String, Object>> explain(@RequestBody RecommendRequest request) {
        return Result.ok(aiService.explain(request));
    }

    @PostMapping("/plan-audit/{planId}")
    public Result<Map<String, Object>> planAudit(@PathVariable("planId") Long planId) {
        if (UserContext.getUserId() == null) {
            throw new BizException(401, "登录后才能使用 AI 方案体检");
        }
        return Result.ok(aiService.audit(planId));
    }
}
