package com.linfan.gaokao.user.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 安全配置。
 *
 * 说明：登录鉴权由网关统一完成（校验 JWT + Redis 白名单），
 * 业务服务不再配置 Spring Security 过滤器链，这里只提供 BCrypt 密码编码器。
 * 好处是各服务无需重复引入安全框架，鉴权逻辑集中在一处。
 */
@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
