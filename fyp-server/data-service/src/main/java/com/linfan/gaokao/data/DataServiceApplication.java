package com.linfan.gaokao.data;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 数据服务启动类：院校/专业查询、录取数据检索、一分一段（模块3+4+5）。
 */
@SpringBootApplication(scanBasePackages = "com.linfan.gaokao")
@EnableDiscoveryClient
@MapperScan("com.linfan.gaokao.data.mapper")
public class DataServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DataServiceApplication.class, args);
    }
}
