package com.linfan.gaokao.user.controller;

import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.PageResult;
import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.common.UserContext;
import com.linfan.gaokao.user.service.AdminUserService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理后台-用户管理接口（模块10）。
 */
@RestController
@RequestMapping("/api/user/admin")
public class AdminUserController {

    private static final long MAX_PAGE_SIZE = 100;

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping("/users/stats")
    public Result<Map<String, Object>> stats() {
        requireAdmin();
        return Result.ok(adminUserService.stats());
    }

    @GetMapping("/users")
    public Result<PageResult<Map<String, Object>>> users(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String role,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        requireAdmin();
        return Result.ok(adminUserService.page(keyword, role, page, clampSize(size)));
    }

    @PostMapping("/users/{id}/status")
    public Result<Map<String, Object>> updateStatus(@PathVariable("id") Long id,
                                                    @RequestParam Integer status) {
        requireAdmin();
        return Result.ok(adminUserService.updateStatus(id, status));
    }

    @PostMapping("/users/{id}/reset-password")
    public Result<Map<String, Object>> resetPassword(@PathVariable("id") Long id) {
        requireAdmin();
        return Result.ok(adminUserService.resetPassword(id));
    }

    private void requireAdmin() {
        if (!UserContext.isAdmin()) {
            throw new BizException("仅管理员可访问该接口");
        }
    }

    private long clampSize(long size) {
        if (size < 1) {
            return 1;
        }
        return Math.min(size, MAX_PAGE_SIZE);
    }
}
