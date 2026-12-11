package com.linfan.gaokao.data.controller;

import com.linfan.gaokao.common.Result;
import com.linfan.gaokao.data.service.AdminDataService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录用户可读的公共数据接口（公告等）。
 */
@RestController
@RequestMapping("/api/data")
public class PublicDataController {

    private final AdminDataService adminDataService;

    public PublicDataController(AdminDataService adminDataService) {
        this.adminDataService = adminDataService;
    }

    @GetMapping("/notice")
    public Result<Map<String, Object>> notice() {
        return Result.ok(adminDataService.publicNotice());
    }
}
