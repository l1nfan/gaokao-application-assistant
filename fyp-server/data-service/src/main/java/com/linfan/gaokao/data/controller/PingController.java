package com.linfan.gaokao.data.controller;

import com.linfan.gaokao.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 服务连通性探针（骨架阶段自检用）。
 */
@RestController
@RequestMapping("/api/data")
public class PingController {

    @GetMapping("/ping")
    public Result<Map<String, Object>> ping() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "data-service");
        data.put("status", "UP");
        return Result.ok(data);
    }
}
