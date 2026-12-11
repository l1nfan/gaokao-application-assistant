package com.linfan.gaokao.common;

/**
 * 当前登录用户上下文。
 * 由 {@link UserContextFilter} 从网关透传的请求头中解析并写入，业务层通过
 * {@link #getUserId()} / {@link #getRole()} 获取，避免每个接口重复解析 token。
 */
public final class UserContext {

    /**
     * 登录用户信息。
     *
     * @param userId 用户 ID
     * @param role   角色
     * @param jti    token 唯一标识，登出时用于删除 Redis 白名单
     */
    public record LoginUser(Long userId, String role, String jti) {
    }

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    public static Long getUserId() {
        LoginUser user = HOLDER.get();
        return user == null ? null : user.userId();
    }

    public static String getRole() {
        LoginUser user = HOLDER.get();
        return user == null ? null : user.role();
    }

    public static boolean isAdmin() {
        return Constants.ROLE_ADMIN.equals(getRole());
    }

    public static void clear() {
        HOLDER.remove();
    }
}
