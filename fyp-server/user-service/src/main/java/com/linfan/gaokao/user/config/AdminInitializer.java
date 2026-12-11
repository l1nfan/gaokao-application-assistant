package com.linfan.gaokao.user.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.user.entity.SysUser;
import com.linfan.gaokao.user.mapper.SysUserMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 启动时初始化管理员账号（仅当不存在时创建）。
 * 默认账号 admin / admin123，密码可通过环境变量 ADMIN_INIT_PASSWORD 覆盖。
 */
@Component
public class AdminInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminInitializer.class);

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;

    @Value("${gaokao.admin.init-password:admin123}")
    private String initPassword;

    public AdminInitializer(SysUserMapper userMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long exists = userMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, "admin"));
        if (exists != null && exists > 0) {
            return;
        }
        SysUser admin = new SysUser();
        admin.setUsername("admin");
        admin.setPasswordHash(passwordEncoder.encode(initPassword));
        admin.setRole(Constants.ROLE_ADMIN);
        admin.setStatus(1);
        userMapper.insert(admin);
        log.warn("已创建初始管理员账号 admin，请尽快登录并修改密码");
    }
}
