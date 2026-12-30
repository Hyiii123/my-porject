package com.zhiwen.monolith.config;

import com.alibaba.fastjson2.JSON;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.constant.HttpStatus;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.TokenConstants;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.utils.JwtUtils;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.redis.service.RedisService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 轻量单体内置网关过滤器（完整替代 zhiwen-gateway，零额外 JVM 进程）。
 *
 * <p>核心职责与原 Spring Cloud Gateway 保持 100% 协议一致：
 * 1. 封锁外部直接访问 /__mod/** 内部模块路由；
 * 2. 无条件剥离外部伪造的 from-source / user_id / username / user_key 请求头；
 * 3. 白名单放行与 JWT + Redis L1 缓存鉴权（登出/封号实时驱逐）；
 * 4. 按 zhiwen-gateway-dev.yml 精确路由优先级重写路径并 forward 到对应领域模块。</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class MonolithGatewayFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(MonolithGatewayFilter.class);

    private static final Set<String> SCRUBBED_HEADERS = Set.of(
            SecurityConstants.FROM_SOURCE.toLowerCase(Locale.ROOT),
            SecurityConstants.DETAILS_USER_ID.toLowerCase(Locale.ROOT),
            SecurityConstants.DETAILS_USERNAME.toLowerCase(Locale.ROOT),
            SecurityConstants.USER_KEY.toLowerCase(Locale.ROOT)
    );

    private final MonolithIgnoreWhiteProperties ignoreWhite;
    private final RedisService redisService;

    private static final class CachedAuthPrincipal {
        static final CachedAuthPrincipal INVALID_TOKEN = new CachedAuthPrincipal(null, null, null, null, "令牌已过期或验证不正确！");
        static final CachedAuthPrincipal EXPIRED_SESSION = new CachedAuthPrincipal(null, null, null, null, "登录状态已过期");
        static final CachedAuthPrincipal INVALID_CLAIMS = new CachedAuthPrincipal(null, null, null, null, "令牌验证失败");

        final String tokenKey;
        final String encodedUserKey;
        final String encodedUserId;
        final String encodedUsername;
        final String errorMsg;

        CachedAuthPrincipal(String tokenKey, String encodedUserKey, String encodedUserId, String encodedUsername, String errorMsg) {
            this.tokenKey = tokenKey;
            this.encodedUserKey = encodedUserKey;
            this.encodedUserId = encodedUserId;
            this.encodedUsername = encodedUsername;
            this.errorMsg = errorMsg;
        }

        boolean isValid() {
            return errorMsg == null;
        }
    }

    private final ConcurrentHashMap<String, Set<String>> tokenKeyToRawTokens = new ConcurrentHashMap<>();

    private final Cache<String, Boolean> tokenLoginCache = Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build();

    private final Cache<String, CachedAuthPrincipal> tokenAuthCache = Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .<String, CachedAuthPrincipal>removalListener((rawToken, principal, cause) -> {
                if (rawToken != null && principal != null && principal.tokenKey != null) {
                    Set<String> set = tokenKeyToRawTokens.get(principal.tokenKey);
                    if (set != null) {
                        set.remove(rawToken);
                        if (set.isEmpty()) {
                            tokenKeyToRawTokens.remove(principal.tokenKey, set);
                        }
                    }
                }
            })
            .build();

    public MonolithGatewayFilter(MonolithIgnoreWhiteProperties ignoreWhite, RedisService redisService) {
        this.ignoreWhite = ignoreWhite;
        this.redisService = redisService;
    }

    public void evictLocalToken(String tokenKey) {
        if (StringUtils.isNotEmpty(tokenKey)) {
            tokenLoginCache.invalidate(tokenKey);
            Set<String> rawTokens = tokenKeyToRawTokens.remove(tokenKey);
            if (rawTokens != null && !rawTokens.isEmpty()) {
                tokenAuthCache.invalidateAll(rawTokens);
            }
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        if (uri == null) {
            uri = "/";
        }

        // 0. 严禁外部直接访问内部隔离前缀
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/") || uri.equals(MonolithWebConfig.INTERNAL_PREFIX)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(JSON.toJSONString(R.fail(404, "Not Found")));
            return;
        }

        // 1. 浏览器 CORS 预检直接放行
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            String origin = request.getHeader("Origin");
            if (StringUtils.isNotEmpty(origin)) {
                response.setHeader("Access-Control-Allow-Origin", origin);
                response.setHeader("Vary", "Origin");
            } else {
                response.setHeader("Access-Control-Allow-Origin", "*");
            }
            response.setHeader("Access-Control-Allow-Credentials", "true");
            response.setHeader("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,PATCH,OPTIONS");
            String reqHeaders = request.getHeader("Access-Control-Request-Headers");
            response.setHeader("Access-Control-Allow-Headers", StringUtils.isNotEmpty(reqHeaders) ? reqHeaders : "*");
            response.setHeader("Access-Control-Max-Age", "3600");
            response.setStatus(HttpServletResponse.SC_OK);
            return;
        }

        // 2. 登出/强退/状态变更即时驱逐 L1 令牌缓存
        if (uri.contains("/logout") || uri.contains("/forceLogout") || uri.contains("/changeStatus")) {
            String rawToken = extractToken(request);
            if (StringUtils.isNotEmpty(rawToken)) {
                tokenAuthCache.invalidate(rawToken);
                Claims evictClaims = JwtUtils.parseToken(rawToken);
                if (evictClaims != null) {
                    evictLocalToken(CacheConstants.LOGIN_TOKEN_KEY + JwtUtils.getUserKey(evictClaims));
                }
            }
        }

        // 3. 剥离外部伪造的内部头
        Map<String, String> injectedHeaders = new LinkedHashMap<>();

        // 4. 白名单校验与 JWT/Redis 鉴权
        if (!isWhitelisted(uri)) {
            String token = extractToken(request);
            if (StringUtils.isEmpty(token)) {
                writeUnauthorized(response, uri, "令牌不能为空");
                return;
            }
            CachedAuthPrincipal principal = resolvePrincipal(token);
            if (principal == null || !principal.isValid()) {
                tokenAuthCache.invalidate(token);
                writeUnauthorized(response, uri, principal != null ? principal.errorMsg : "令牌验证失败");
                return;
            }
            injectedHeaders.put(SecurityConstants.USER_KEY, principal.encodedUserKey);
            injectedHeaders.put(SecurityConstants.DETAILS_USER_ID, principal.encodedUserId);
            injectedHeaders.put(SecurityConstants.DETAILS_USERNAME, principal.encodedUsername);
        }

        HttpServletRequest sanitized = new SanitizedHeaderRequestWrapper(request, injectedHeaders);

        // 5. 按网关路由优先级重写并 forward 至内部模块前缀
        String targetPath = resolveModulePath(uri);
        if (targetPath != null) {
            sanitized.getRequestDispatcher(targetPath).forward(sanitized, response);
            return;
        }

        // /profile/**, /actuator/**, /health, /monolith/**, / 等直通路径
        filterChain.doFilter(sanitized, response);
    }

    private boolean isWhitelisted(String uri) {
        if ("/".equals(uri) || "/health".equals(uri)
                || uri.startsWith("/actuator/") || uri.startsWith("/monolith/")
                || uri.startsWith("/profile/")) {
            return true;
        }
        return StringUtils.matches(uri, ignoreWhite.getWhites());
    }

    private CachedAuthPrincipal resolvePrincipal(String token) {
        CachedAuthPrincipal cached = tokenAuthCache.getIfPresent(token);
        if (cached != null) {
            return cached;
        }
        return tokenAuthCache.get(token, raw -> {
            Claims claims = JwtUtils.parseToken(raw);
            if (claims == null) {
                return CachedAuthPrincipal.INVALID_TOKEN;
            }
            String userkey = JwtUtils.getUserKey(claims);
            String tokenKey = CacheConstants.LOGIN_TOKEN_KEY + userkey;
            Boolean isLogin = tokenLoginCache.getIfPresent(tokenKey);
            if (isLogin == null) {
                isLogin = redisService.hasKey(tokenKey);
                if (Boolean.TRUE.equals(isLogin)) {
                    tokenLoginCache.put(tokenKey, Boolean.TRUE);
                }
            }
            if (!Boolean.TRUE.equals(isLogin)) {
                return CachedAuthPrincipal.EXPIRED_SESSION;
            }
            String userid = JwtUtils.getUserId(claims);
            String username = JwtUtils.getUserName(claims);
            if (StringUtils.isEmpty(userid) || StringUtils.isEmpty(username)) {
                return CachedAuthPrincipal.INVALID_CLAIMS;
            }
            tokenKeyToRawTokens.computeIfAbsent(tokenKey, k -> ConcurrentHashMap.newKeySet()).add(raw);
            return new CachedAuthPrincipal(
                    tokenKey,
                    ServletUtils.urlEncode(userkey),
                    ServletUtils.urlEncode(userid),
                    ServletUtils.urlEncode(username),
                    null);
        });
    }

    /**
     * 与 deploy/nacos/zhiwen-gateway-dev.yml 保持 100% 路由优先级一致。
     */
    static String resolveModulePath(String uri) {
        if ("/as/roles".equals(uri)) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/system/roles";
        }
        if (matchesPrefix(uri, "/as")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/auth" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/auth")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/auth" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/system") || matchesPrefix(uri, "/us")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/system" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/file/profile")) {
            // /file/profile/** 对应 LocalSysFileServiceImpl 返回的静态资源路径，直通 ResourcesConfig (/profile/**)
            return stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/file") || matchesPrefix(uri, "/ms")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/file" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/customer")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/customer" + stripFirstSegment(uri);
        }
        // 旧客服路径必须在通用 /cs/** 之前匹配
        if (matchesPrefix(uri, "/cs/customer-service")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/customer" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/cs") || matchesPrefix(uri, "/ss")
                || matchesPrefix(uri, "/ls") || matchesPrefix(uri, "/es")
                || matchesPrefix(uri, "/rs") || matchesPrefix(uri, "/ds")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/education" + stripFirstSegment(uri);
        }
        if (matchesPrefix(uri, "/ts") || matchesPrefix(uri, "/prs") || matchesPrefix(uri, "/ps")) {
            return MonolithWebConfig.INTERNAL_PREFIX + "/trade" + stripFirstSegment(uri);
        }
        return null;
    }

    private static boolean matchesPrefix(String uri, String prefix) {
        return uri.equals(prefix) || uri.startsWith(prefix + "/");
    }

    private static String stripFirstSegment(String uri) {
        int idx = uri.indexOf('/', 1);
        return idx < 0 ? "/" : uri.substring(idx);
    }

    private String extractToken(HttpServletRequest request) {
        String token = request.getHeader(TokenConstants.AUTHENTICATION);
        if (StringUtils.isEmpty(token) || "null".equalsIgnoreCase(token.trim()) || "undefined".equalsIgnoreCase(token.trim())) {
            return null;
        }
        if (token.startsWith(TokenConstants.PREFIX)) {
            token = token.replaceFirst(TokenConstants.PREFIX, StringUtils.EMPTY).trim();
        }
        if (StringUtils.isEmpty(token) || "null".equalsIgnoreCase(token.trim()) || "undefined".equalsIgnoreCase(token.trim())) {
            return null;
        }
        return token;
    }

    private void writeUnauthorized(HttpServletResponse response, String uri, String msg) throws IOException {
        log.debug("[MonolithGatewayFilter] 鉴权拦截 path={}, msg={}", uri, msg);
        response.setStatus(HttpServletResponse.SC_OK);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(JSON.toJSONString(R.fail(HttpStatus.UNAUTHORIZED, msg)));
    }

    private static final class SanitizedHeaderRequestWrapper extends HttpServletRequestWrapper {
        private final Map<String, String> injectedLowerKeyMap;
        private final Map<String, String> injectedCanonicalMap;

        SanitizedHeaderRequestWrapper(HttpServletRequest request, Map<String, String> injected) {
            super(request);
            this.injectedLowerKeyMap = new LinkedHashMap<>();
            this.injectedCanonicalMap = new LinkedHashMap<>();
            if (injected != null) {
                injected.forEach((k, v) -> {
                    if (k != null && v != null) {
                        this.injectedLowerKeyMap.put(k.toLowerCase(Locale.ROOT), v);
                        this.injectedCanonicalMap.put(k, v);
                    }
                });
            }
        }

        @Override
        public String getHeader(String name) {
            if (name == null) {
                return null;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (injectedLowerKeyMap.containsKey(lower)) {
                return injectedLowerKeyMap.get(lower);
            }
            if (SCRUBBED_HEADERS.contains(lower)) {
                return null;
            }
            return super.getHeader(name);
        }

        @Override
        public Enumeration<String> getHeaders(String name) {
            if (name == null) {
                return Collections.emptyEnumeration();
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (injectedLowerKeyMap.containsKey(lower)) {
                return Collections.enumeration(Collections.singletonList(injectedLowerKeyMap.get(lower)));
            }
            if (SCRUBBED_HEADERS.contains(lower)) {
                return Collections.emptyEnumeration();
            }
            return super.getHeaders(name);
        }

        @Override
        public Enumeration<String> getHeaderNames() {
            Set<String> names = new LinkedHashSet<>();
            Enumeration<String> orig = super.getHeaderNames();
            if (orig != null) {
                while (orig.hasMoreElements()) {
                    String n = orig.nextElement();
                    if (n != null && !SCRUBBED_HEADERS.contains(n.toLowerCase(Locale.ROOT))) {
                        names.add(n);
                    }
                }
            }
            names.addAll(injectedCanonicalMap.keySet());
            return Collections.enumeration(names);
        }
    }
}
