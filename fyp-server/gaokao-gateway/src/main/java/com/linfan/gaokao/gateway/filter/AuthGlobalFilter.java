package com.linfan.gaokao.gateway.filter;

import com.linfan.gaokao.common.Constants;
import com.linfan.gaokao.common.JwtUtil;
import io.jsonwebtoken.Claims;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 网关统一鉴权过滤器。
 *
 * 流程：
 *   1. 白名单路径（登录/注册/找回密码）直接放行；
 *   2. 其余 /api/** 请求必须携带 Bearer token；
 *   3. 校验 JWT 签名与有效期，并确认 token 未被登出（Redis 白名单）；
 *   4. 移除客户端伪造的 X-User-Id / X-User-Role 头，写入真实值透传给下游服务。
 */
@Component
public class AuthGlobalFilter implements GlobalFilter, Ordered {

    /** 无需登录即可访问的路径 */
    private static final List<String> WHITE_LIST = List.of(
            "/api/user/auth/login",
            "/api/user/auth/register",
            "/api/user/auth/captcha",
            "/api/user/auth/email-code",
            "/api/user/auth/reset-password",
            "/api/user/ping"
    );

    /**
     * 游客可访问的只读公共数据接口（仅 GET）。
     * 注意：不包含 /api/data/admin 下的管理接口。
     */
    private static final List<String> PUBLIC_DATA_PREFIXES = List.of(
            "/api/data/university/",
            "/api/data/major/",
            "/api/data/score/",
            "/api/data/ranking/"
    );

    private static final String PUBLIC_NOTICE_PATH = "/api/data/notice";

    /** 游客可直接体验智能推荐（只读计算，不写数据） */
    private static final String PUBLIC_RECOMMENDATION_PATH = "/api/recommend/recommendation";

    /** 游客可直接体验 AI 条件解析/结果解读；方案体检需要登录 */
    private static final List<String> PUBLIC_AI_POST_PATHS = List.of(
            "/api/recommend/ai/intent",
            "/api/recommend/ai/explain"
    );

    private final ReactiveStringRedisTemplate redisTemplate;

    public AuthGlobalFilter(ReactiveStringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();

        // 无论是否需要鉴权，都先清掉客户端可能伪造的身份头/内部令牌头，
        // 再由网关写入真实身份（鉴权后）与内部调用令牌，供下游服务校验。
        ServerWebExchange.Builder builder = exchange.mutate()
                .request(r -> r.headers(headers -> {
                    headers.remove(Constants.HEADER_USER_ID);
                    headers.remove(Constants.HEADER_ROLE);
                    headers.remove(Constants.HEADER_TOKEN_ID);
                    headers.remove(Constants.HEADER_INTERNAL_TOKEN);
                    headers.set(Constants.HEADER_INTERNAL_TOKEN, Constants.internalToken());
                }));

        String token = resolveToken(exchange.getRequest().getHeaders());
        if (isWhiteListed(path, exchange.getRequest().getMethod(), token)) {
            return chain.filter(builder.build());
        }

        if (token == null) {
            return unauthorized(exchange, "未登录或登录已过期");
        }

        Claims claims;
        try {
            claims = JwtUtil.parse(token);
        } catch (Exception e) {
            return unauthorized(exchange, "登录凭证无效或已过期");
        }

        String jti = claims.getId();
        String userId = claims.getSubject();
        String role = claims.get(Constants.HEADER_ROLE, String.class);

        // Redis 白名单：登出后该 token 被删除，即视为失效
        return redisTemplate.hasKey(Constants.REDIS_TOKEN_PREFIX + jti)
                .defaultIfEmpty(false)
                .flatMap(exists -> {
                    if (!Boolean.TRUE.equals(exists)) {
                        return unauthorized(exchange, "登录已失效，请重新登录");
                    }
                    ServerWebExchange mutated = builder.request(r -> r.headers(headers -> {
                        headers.set(Constants.HEADER_USER_ID, userId);
                        headers.set(Constants.HEADER_ROLE, role == null ? "" : role);
                        headers.set(Constants.HEADER_TOKEN_ID, jti);
                        // 二次 request 头修改可能覆盖前一次设置，这里重新写入内部令牌
                        headers.set(Constants.HEADER_INTERNAL_TOKEN, Constants.internalToken());
                    })).build();
                    return chain.filter(mutated);
                })
                .onErrorResume(e -> unauthorized(exchange, "鉴权服务异常，请稍后重试"));
    }

    private String resolveToken(HttpHeaders headers) {
        String header = headers.getFirst(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        return null;
    }

    /**
     * 白名单：
     * 1. 登录/注册/找回密码/探活；
     * 2. 方案只读分享（/api/recommend/share/**）；
     * 3. 游客只读数据接口（仅 GET）：院校/专业/录取/位次/公告；
     * 4. 游客智能推荐（仅 POST 且未携带 token；携带 token 时仍走鉴权以读取考生档案）。
     */
    private boolean isWhiteListed(String path, HttpMethod method, String token) {
        if (WHITE_LIST.contains(path) || path.startsWith("/api/recommend/share/")) {
            return true;
        }
        if (HttpMethod.GET.equals(method)) {
            return PUBLIC_NOTICE_PATH.equals(path)
                    || "/api/recommend/ai/status".equals(path)
                    || PUBLIC_DATA_PREFIXES.stream().anyMatch(path::startsWith);
        }
        if (HttpMethod.POST.equals(method) && token == null
                && (PUBLIC_RECOMMENDATION_PATH.equals(path) || PUBLIC_AI_POST_PATHS.contains(path))) {
            return true;
        }
        return false;
    }

    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        String body = "{\"code\":401,\"message\":\"" + message + "\",\"data\":null}";
        DataBuffer buffer = exchange.getResponse().bufferFactory()
                .wrap(body.getBytes(StandardCharsets.UTF_8));
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        return -100;
    }
}
