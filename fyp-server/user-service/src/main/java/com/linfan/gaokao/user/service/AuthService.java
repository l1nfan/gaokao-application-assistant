package com.linfan.gaokao.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.linfan.gaokao.common.BizException;
import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.common.JwtUtil;
import com.linfan.gaokao.user.dto.ChangePasswordRequest;
import com.linfan.gaokao.user.dto.EmailCodeRequest;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 认证服务：注册、登录、登出、当前用户、找回密码。
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String INVITE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final Duration CAPTCHA_TTL = Duration.ofMinutes(5);
    private static final Duration EMAIL_SEND_COOLDOWN = Duration.ofSeconds(60);
    private static final int EMAIL_MAX_ATTEMPTS = 5;
    private static final String EMAIL_SCENE_REGISTER = "REGISTER";
    private static final String EMAIL_SCENE_RESET = "RESET";

    private final SysUserMapper userMapper;
    private final StudentProfileMapper profileMapper;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate redisTemplate;
    private final JavaMailSender mailSender;

    /**
     * 演示模式：为 true 时验证码直接在响应中返回。
     * 生产环境应接入短信/邮件网关并设为 false。
     */
    @Value("${gaokao.security.captcha-mock:true}")
    private boolean captchaMock;

    /** 邮箱验证码是否真实发送；false 时返回 mock 验证码，方便本地开发。 */
    @Value("${gaokao.security.mail-enabled:false}")
    private boolean mailEnabled;

    @Value("${gaokao.security.mail-from:}")
    private String mailFrom;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    public AuthService(SysUserMapper userMapper,
                       StudentProfileMapper profileMapper,
                       PasswordEncoder passwordEncoder,
                       StringRedisTemplate redisTemplate,
                       JavaMailSender mailSender) {
        this.userMapper = userMapper;
        this.profileMapper = profileMapper;
        this.passwordEncoder = passwordEncoder;
        this.redisTemplate = redisTemplate;
        this.mailSender = mailSender;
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
        String email = normalizeEmail(req.getEmail());
        if (email != null) {
            if (!StringUtils.hasText(req.getCode())) {
                throw new BizException("请先获取邮箱验证码");
            }
            verifyEmailCode(email, EMAIL_SCENE_REGISTER, req.getCode());
            if (findByEmail(email) != null) {
                throw new BizException("该邮箱已注册");
            }
        }

        SysUser user = new SysUser();
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        user.setPhone(emptyToNull(req.getPhone()));
        user.setEmail(email);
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
     * 发送邮箱验证码。REGISTER 用于注册，RESET 用于找回密码。
     * mail-enabled=false 时返回 mock 验证码，便于本地联调；true 时通过 QQ SMTP 真实发送。
     */
    public Map<String, Object> sendEmailCode(EmailCodeRequest request) {
        if (request == null) {
            throw new BizException("请求参数不能为空");
        }
        String email = normalizeEmail(request.getEmail());
        if (email == null) {
            throw new BizException("邮箱不能为空");
        }
        String scene = request.getScene() == null ? "" : request.getScene().trim().toUpperCase(Locale.ROOT);
        if (!EMAIL_SCENE_REGISTER.equals(scene) && !EMAIL_SCENE_RESET.equals(scene)) {
            throw new BizException("验证码场景不合法");
        }

        String cooldownKey = emailCooldownKey(email, scene);
        if (Boolean.TRUE.equals(redisTemplate.hasKey(cooldownKey))) {
            throw new BizException("验证码发送太频繁，请 60 秒后再试");
        }
        if (EMAIL_SCENE_REGISTER.equals(scene) && findByEmail(email) != null) {
            throw new BizException("该邮箱已注册");
        }
        if (EMAIL_SCENE_RESET.equals(scene) && findByEmail(email) == null) {
            throw new BizException("该邮箱未注册");
        }

        String code = String.format("%06d", RANDOM.nextInt(1000000));
        redisTemplate.opsForValue().set(emailCodeKey(email, scene), code, CAPTCHA_TTL);
        redisTemplate.opsForValue().set(cooldownKey, "1", EMAIL_SEND_COOLDOWN);
        redisTemplate.delete(emailFailKey(email, scene));

        if (!mailEnabled) {
            return Map.of("mock", true, "code", code, "expireSeconds", CAPTCHA_TTL.toSeconds(),
                    "message", "演示模式：邮箱验证码已生成");
        }
        try {
            sendMail(email, code, scene);
        } catch (MailException | BizException e) {
            redisTemplate.delete(emailCodeKey(email, scene));
            redisTemplate.delete(cooldownKey);
            log.warn("邮箱验证码发送失败: {}", e.getMessage());
            throw new BizException("邮件发送失败，请检查邮箱配置或稍后重试");
        }
        return Map.of("mock", false, "expireSeconds", CAPTCHA_TTL.toSeconds(),
                "message", "验证码已发送到邮箱，请查收");
    }

    private void sendMail(String email, String code, String scene) {
        String from = StringUtils.hasText(mailFrom) ? mailFrom : mailUsername;
        if (!StringUtils.hasText(from)) {
            throw new BizException("发件邮箱未配置");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(email);
        message.setSubject(EMAIL_SCENE_REGISTER.equals(scene)
                ? "【高考志愿辅助】注册验证码" : "【高考志愿辅助】找回密码验证码");
        message.setText("您好：\n\n您的验证码是：" + code + "\n验证码 5 分钟内有效，请勿转发给他人。\n\n如非本人操作，请忽略本邮件。");
        mailSender.send(message);
    }

    private void verifyEmailCode(String email, String scene, String code) {
        if (!StringUtils.hasText(code)) {
            throw new BizException("请输入邮箱验证码");
        }
        String key = emailCodeKey(email, scene);
        String cached = redisTemplate.opsForValue().get(key);
        if (cached == null) {
            throw new BizException("验证码已过期，请重新获取");
        }
        if (!cached.equals(code.trim())) {
            String failKey = emailFailKey(email, scene);
            Long attempts = redisTemplate.opsForValue().increment(failKey);
            if (attempts != null && attempts == 1L) {
                redisTemplate.expire(failKey, CAPTCHA_TTL);
            }
            if (attempts != null && attempts >= EMAIL_MAX_ATTEMPTS) {
                redisTemplate.delete(key);
                throw new BizException("验证码错误次数过多，请重新获取");
            }
            throw new BizException("验证码错误");
        }
        redisTemplate.delete(key);
        redisTemplate.delete(emailFailKey(email, scene));
    }

    private String emailCodeKey(String email, String scene) {
        return "captcha:email:" + scene + ":" + email;
    }

    private String emailCooldownKey(String email, String scene) {
        return "captcha:email:cooldown:" + scene + ":" + email;
    }

    private String emailFailKey(String email, String scene) {
        return "captcha:email:fail:" + scene + ":" + email;
    }

    private String normalizeEmail(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        String email = value.trim().toLowerCase(Locale.ROOT);
        return email.contains("@") ? email : null;
    }

    private SysUser findByEmail(String email) {
        return userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getEmail, email)
                .last("LIMIT 1"));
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
        String account = req.getAccount().trim();
        SysUser user;
        if (account.contains("@")) {
            String email = normalizeEmail(account);
            if (email == null) {
                throw new BizException("邮箱格式不正确");
            }
            verifyEmailCode(email, EMAIL_SCENE_RESET, req.getCode());
            user = findByEmail(email);
        } else {
            String key = Constants.REDIS_CAPTCHA_PREFIX + account;
            String cached = redisTemplate.opsForValue().get(key);
            if (cached == null) {
                throw new BizException("验证码已过期，请重新获取");
            }
            if (!cached.equals(req.getCode().trim())) {
                throw new BizException("验证码错误");
            }
            user = findByAccount(account);
            redisTemplate.delete(key);
        }
        if (user == null) {
            throw new BizException("该账号未注册");
        }
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userMapper.updateById(user);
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
