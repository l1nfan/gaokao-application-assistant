package com.linfan.gaokao.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.common.JwtUtil;
import com.linfan.gaokao.user.dto.ChangePasswordRequest;
import com.linfan.gaokao.user.dto.LoginRequest;
import com.linfan.gaokao.user.dto.LoginResponse;
import com.linfan.gaokao.user.dto.RegisterRequest;
import com.linfan.gaokao.user.dto.ResetPasswordRequest;
import com.linfan.gaokao.user.dto.StudentProfileVO;
import com.linfan.gaokao.user.dto.UserVO;
import com.linfan.gaokao.user.entity.StudentProfile;
import com.linfan.gaokao.user.entity.SysUser;
import com.linfan.gaokao.user.mapper.StudentProfileMapper;
import com.linfan.gaokao.user.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

/**
 * 认证服务：注册、登录、登出、当前用户、找回密码。
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Duration CAPTCHA_TTL = Duration.ofMinutes(5);

    private final SysUserMapper userMapper;
    private final StudentProfileMapper profileMapper;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;

    /**
     * 演示模式：为 true 时验证码直接在响应中返回。
     * 生产环境应接入短信/邮件网关并设为 false。
     */
    @Value("${gaokao.security.captcha-mock:true}")
    private boolean captchaMock;

    public AuthService(SysUserMapper userMapper,
                       StudentProfileMapper profileMapper,
                       PasswordEncoder passwordEncoder,
                       StringRedisTemplate redisTemplate) {
        this.userMapper = userMapper;
        this.profileMapper = profileMapper;
        this.passwordEncoder = passwordEncoder;
        this.redisTemplate = redisTemplate;
    }

    /**
     * 注册。家长与考生共用此接口，管理员账号只能由后台创建。
     */
    @Transactional(rollbackFor = Exception.class)
    public UserVO register(RegisterRequest req) {
        Long exists = userMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.getUsername()));
        if (exists != null && exists > 0) {
            throw new BizException("用户名已存在");
        }

        String role = req.getRole() == null ? Constants.ROLE_STUDENT : req.getRole();

        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setPhone(emptyToNull(req.getPhone()));
        user.setEmail(emptyToNull(req.getEmail()));
        user.setRole(role);
        user.setStatus(1);
        userMapper.insert(user);

        if (Constants.ROLE_STUDENT.equals(role)) {
            StudentProfile profile = new StudentProfile();
            profile.setUserId(user.getId());
            profile.setInviteCode(generateInviteCode());
            profileMapper.insert(profile);
        }

        return buildUserVO(user);
    }

    /**
     * 登录：校验密码后签发 JWT，并把 jti 写入 Redis 白名单（用于登出失效）。
     */
    public LoginResponse login(LoginRequest req) {
        SysUser user = userMapper.selectOne(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, req.getUsername()));
        if (user == null || !passwordEncoder.matches(req.getPassword(), user.getPasswordHash())) {
            throw new BizException("用户名或密码错误");
        }
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw new BizException("账号已被禁用，请联系管理员");
        }

        String jti = UUID.randomUUID().toString().replace("-", "");
        String token = JwtUtil.createToken(user.getId(), user.getRole(), jti);
        redisTemplate.opsForValue().set(
                Constants.REDIS_TOKEN_PREFIX + jti,
                String.valueOf(user.getId()),
                Duration.ofMillis(JwtUtil.getExpireMillis()));

        user.setLastLoginTime(LocalDateTime.now());
        userMapper.updateById(user);

        return new LoginResponse(token, buildUserVO(user));
    }

    /**
     * 登出：删除 Redis 中的 token 白名单，网关后续会拒绝该 token。
     */
    public void logout(String jti) {
        if (jti != null && !jti.isBlank()) {
            redisTemplate.delete(Constants.REDIS_TOKEN_PREFIX + jti);
        }
    }

    /**
     * 查询当前登录用户信息。
     */
    public UserVO currentUser(Long userId) {
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(401, "用户不存在");
        }
        return buildUserVO(user);
    }

    /**
     * 发送找回密码验证码（按手机号或邮箱）。
     * 演示模式下验证码随响应返回；生产环境接入短信/邮件后仅返回成功提示。
     */
    public Map<String, Object> sendCaptcha(String account) {
        if (account == null || account.isBlank()) {
            throw new BizException("账号不能为空");
        }
        SysUser user = findByAccount(account.trim());
        if (user == null) {
            throw new BizException("该账号未注册");
        }

        String code = String.format("%06d", RANDOM.nextInt(1000000));
        redisTemplate.opsForValue().set(Constants.REDIS_CAPTCHA_PREFIX + account.trim(), code, CAPTCHA_TTL);

        if (captchaMock) {
            return Map.of("mock", true, "code", code, "expireSeconds", CAPTCHA_TTL.toSeconds());
        }
        return Map.of("mock", false, "expireSeconds", CAPTCHA_TTL.toSeconds());
    }

    /**
     * 登录后修改密码：校验原密码后更新为新密码。
     */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, ChangePasswordRequest req) {
        if (userId == null) {
            throw new BizException(401, "请先登录");
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(401, "用户不存在");
        }
        if (!passwordEncoder.matches(req.getOldPassword(), user.getPasswordHash())) {
            throw new BizException("原密码不正确");
        }
        if (passwordEncoder.matches(req.getNewPassword(), user.getPasswordHash())) {
            throw new BizException("新密码不能与原密码相同");
        }
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userMapper.updateById(user);
    }

    /**
     * 找回密码：校验验证码后重置密码。
     */
    @Transactional(rollbackFor = Exception.class)
    public void resetPassword(ResetPasswordRequest req) {
        String key = Constants.REDIS_CAPTCHA_PREFIX + req.getAccount().trim();
        String cached = redisTemplate.opsForValue().get(key);
        if (cached == null) {
            throw new BizException("验证码已过期，请重新获取");
        }
        if (!cached.equals(req.getCode().trim())) {
            throw new BizException("验证码错误");
        }

        SysUser user = findByAccount(req.getAccount().trim());
        if (user == null) {
            throw new BizException("该账号未注册");
        }
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userMapper.updateById(user);
        redisTemplate.delete(key);
    }

    private SysUser findByAccount(String account) {
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getPhone, account)
                .or()
                .eq(SysUser::getEmail, account)
                .last("LIMIT 1"));
    }

    /**
     * 组装脱敏用户信息；考生附带档案。
     */
    public UserVO buildUserVO(SysUser user) {
        UserVO vo = new UserVO();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setRole(user.getRole());
        vo.setPhone(user.getPhone());
        vo.setEmail(user.getEmail());
        if (Constants.ROLE_STUDENT.equals(user.getRole())) {
            StudentProfile profile = profileMapper.selectOne(
                    new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getUserId, user.getId()));
            vo.setProfile(StudentProfileVO.from(profile));
        }
        return vo;
    }

    /**
     * 生成 6 位邀请码（去除易混淆字符），保证唯一。
     */
    public String generateInviteCode() {
        for (int attempt = 0; attempt < 10; attempt++) {
            StringBuilder sb = new StringBuilder(6);
            for (int i = 0; i < 6; i++) {
                sb.append(INVITE_CHARS.charAt(RANDOM.nextInt(INVITE_CHARS.length())));
            }
            String code = sb.toString();
            Long exists = profileMapper.selectCount(
                    new LambdaQueryWrapper<StudentProfile>().eq(StudentProfile::getInviteCode, code));
            if (exists == null || exists == 0) {
                return code;
            }
        }
        throw new BizException("邀请码生成失败，请重试");
    }

    private String emptyToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
