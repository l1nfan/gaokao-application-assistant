package com.linfan.gaokao.recommend;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 推荐与评估服务启动类（模块6+7+8+9）。
 *
 * 已开启 MySQL 数据源：概率内核需要读取录取数据（major_admission_score）与一分一段（score_ranking）。
 */
@SpringBootApplication(scanBasePackages = "com.linfan.gaokao")
@EnableDiscoveryClient
@MapperScan("com.linfan.gaokao.recommend.mapper")
public class RecommendServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RecommendServiceApplication.class, args);
    }
}
