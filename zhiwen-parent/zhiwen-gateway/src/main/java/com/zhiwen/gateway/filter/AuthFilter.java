package com.zhiwen.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.constant.HttpStatus;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.TokenConstants;
import com.zhiwen.common.core.utils.JwtUtils;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.gateway.config.properties.IgnoreWhiteProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import io.jsonwebtoken.Claims;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Mono;

/**
 * 网关鉴权
 *
 * @author zhiwen
 */
@Component
public class AuthFilter implements GlobalFilter, Ordered
{
    private static final Logger log = LoggerFactory.getLogger(AuthFilter.class);

    // 排除过滤的 uri 地址，nacos自行添加
    @Autowired
    private IgnoreWhiteProperties ignoreWhite;

    public static final String TOKEN_EVICT_CHANNEL = "auth:token:evict";

    @Autowired
    private RedisService redisService;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    private static final class CachedAuthPrincipal
    {
        static final CachedAuthPrincipal INVALID_TOKEN = new CachedAuthPrincipal(null, null, null, null, "令牌已过期或验证不正确！");
        static final CachedAuthPrincipal EXPIRED_SESSION = new CachedAuthPrincipal(null, null, null, null, "登录状态已过期");
        static final CachedAuthPrincipal INVALID_CLAIMS = new CachedAuthPrincipal(null, null, null, null, "令牌验证失败");

        final String tokenKey;
        final String encodedUserKey;
        final String encodedUserId;
        final String encodedUsername;
        final String errorMsg;

        CachedAuthPrincipal(String tokenKey, String encodedUserKey, String encodedUserId, String encodedUsername, String errorMsg)
        {
            this.tokenKey = tokenKey;
            this.encodedUserKey = encodedUserKey;
            this.encodedUserId = encodedUserId;
            this.encodedUsername = encodedUsername;
            this.errorMsg = errorMsg;
        }

        boolean isValid()
        {
            return errorMsg == null;
        }
    }

    /**
     * tokenKey -> rawTokens 反向索引，保证 Pub/Sub 驱逐或登出时瞬时清理原始 Token L1 缓存
     */
    private final ConcurrentHashMap<String, Set<String>> tokenKeyToRawTokens = new ConcurrentHashMap<>();

    /**
     * 网关层 L1 鉴权令牌本地极速缓存（15秒短 TTL + Redis Pub/Sub 跨节点实时驱逐，消除登出/封号延迟窗口）
     */
    private final Cache<String, Boolean> tokenLoginCache = Caffeine.newBuilder()
            .maximumSize(20000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build();

    /**
     * 原始 JWT Token -> 已验签解析主体的原子单飞 L1 缓存（消除高频重复 HMAC-SHA512 验签与 Netty 阻塞 Redis 惊群）
     */
    private final Cache<String, CachedAuthPrincipal> tokenAuthCache = Caffeine.newBuilder()
            .maximumSize(20000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .<String, CachedAuthPrincipal>removalListener((rawToken, principal, cause) -> {
                if (rawToken != null && principal != null && principal.tokenKey != null)
                {
                    Set<String> set = tokenKeyToRawTokens.get(principal.tokenKey);
                    if (set != null)
                    {
                        set.remove(rawToken);
                        if (set.isEmpty())
                        {
                            tokenKeyToRawTokens.remove(principal.tokenKey, set);
                        }
                    }
                }
            })
            .build();

    public void evictLocalToken(String tokenKey)
    {
        if (StringUtils.isNotEmpty(tokenKey))
        {
            tokenLoginCache.invalidate(tokenKey);
            Set<String> rawTokens = tokenKeyToRawTokens.remove(tokenKey);
            if (rawTokens != null && !rawTokens.isEmpty())
            {
                tokenAuthCache.invalidateAll(rawTokens);
            }
            log.info("[AuthFilter] 收到令牌即时驱逐信号，已清除 L1 缓存: {}", tokenKey);
        }
    }


    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain)
    {
        ServerHttpRequest request = exchange.getRequest();
        ServerHttpRequest.Builder mutate = request.mutate();

        // 关键安全防线：无条件清除所有外部传入的内部请求头与伪造的用户身份标识
        removeHeader(mutate, SecurityConstants.FROM_SOURCE);
        removeHeader(mutate, SecurityConstants.DETAILS_USER_ID);
        removeHeader(mutate, SecurityConstants.DETAILS_USERNAME);
        removeHeader(mutate, SecurityConstants.USER_KEY);

        String url = request.getURI().getPath();
        // 即使登出/强退/封号接口在白名单内，也必须即时驱逐 L1 缓存并广播跨节点 Pub/Sub 失效信号
        if (url.contains("/logout") || url.contains("/forceLogout") || url.contains("/changeStatus"))
        {
            String rawToken = getToken(request);
            if (StringUtils.isNotEmpty(rawToken))
            {
                tokenAuthCache.invalidate(rawToken);
                Claims evictClaims = JwtUtils.parseToken(rawToken);
                if (evictClaims != null)
                {
                    String evictKey = getTokenKey(JwtUtils.getUserKey(evictClaims));
                    evictLocalToken(evictKey);
                    if (stringRedisTemplate != null)
                    {
                        try
                        {
                            stringRedisTemplate.convertAndSend(TOKEN_EVICT_CHANNEL, evictKey);
                        }
                        catch (Exception ex)
                        {
                            log.debug("[AuthFilter] 广播令牌驱逐消息异常: {}", ex.getMessage());
                        }
                    }
                }
            }
        }
        // 跳过不需要验证的路径
        if (StringUtils.matches(url, ignoreWhite.getWhites()))
        {
            return chain.filter(exchange.mutate().request(mutate.build()).build());
        }
        String token = getToken(request);
        if (StringUtils.isEmpty(token))
        {
            return unauthorizedResponse(exchange, "令牌不能为空");
        }
        CachedAuthPrincipal principal = tokenAuthCache.getIfPresent(token);
        if (principal == null)
        {
            principal = tokenAuthCache.get(token, raw -> {
                Claims claims = JwtUtils.parseToken(raw);
                if (claims == null)
                {
                    return CachedAuthPrincipal.INVALID_TOKEN;
                }
                String userkey = JwtUtils.getUserKey(claims);
                String tokenKey = getTokenKey(userkey);
                Boolean islogin = tokenLoginCache.getIfPresent(tokenKey);
                if (islogin == null)
                {
                    islogin = redisService.hasKey(tokenKey);
                    if (Boolean.TRUE.equals(islogin))
                    {
                        tokenLoginCache.put(tokenKey, Boolean.TRUE);
                    }
                }
                if (!Boolean.TRUE.equals(islogin))
                {
                    return CachedAuthPrincipal.EXPIRED_SESSION;
                }
                String userid = JwtUtils.getUserId(claims);
                String username = JwtUtils.getUserName(claims);
                if (StringUtils.isEmpty(userid) || StringUtils.isEmpty(username))
                {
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
        if (principal == null || !principal.isValid())
        {
            tokenAuthCache.invalidate(token);
            return unauthorizedResponse(exchange, principal != null ? principal.errorMsg : "令牌验证失败");
        }

        // 设置已预编码的用户信息到请求
        mutate.header(SecurityConstants.USER_KEY, principal.encodedUserKey);
        mutate.header(SecurityConstants.DETAILS_USER_ID, principal.encodedUserId);
        mutate.header(SecurityConstants.DETAILS_USERNAME, principal.encodedUsername);
        // 内部请求来源参数再次确保清除
        removeHeader(mutate, SecurityConstants.FROM_SOURCE);
        return chain.filter(exchange.mutate().request(mutate.build()).build());
    }

    private void addHeader(ServerHttpRequest.Builder mutate, String name, Object value)
    {
        if (value == null)
        {
            return;
        }
        String valueStr = value.toString();
        String valueEncode = ServletUtils.urlEncode(valueStr);
        mutate.header(name, valueEncode);
    }

    private void removeHeader(ServerHttpRequest.Builder mutate, String name)
    {
        mutate.headers(httpHeaders -> httpHeaders.remove(name));
    }

    private Mono<Void> unauthorizedResponse(ServerWebExchange exchange, String msg)
    {
        log.error("[鉴权异常处理]请求路径:{}", exchange.getRequest().getPath());
        return ServletUtils.webFluxResponseWriter(exchange.getResponse(), msg, HttpStatus.UNAUTHORIZED);
    }

    /**
     * 获取缓存key
     */
    private String getTokenKey(String token)
    {
        return CacheConstants.LOGIN_TOKEN_KEY + token;
    }

    /**
     * 获取请求token
     */
    private String getToken(ServerHttpRequest request)
    {
        String token = request.getHeaders().getFirst(TokenConstants.AUTHENTICATION);
        if (StringUtils.isEmpty(token) || "null".equalsIgnoreCase(token.trim()) || "undefined".equalsIgnoreCase(token.trim()))
        {
            return null;
        }
        // 如果前端设置了令牌前缀，则裁剪掉前缀
        if (token.startsWith(TokenConstants.PREFIX))
        {
            token = token.replaceFirst(TokenConstants.PREFIX, StringUtils.EMPTY).trim();
        }
        if (StringUtils.isEmpty(token) || "null".equalsIgnoreCase(token.trim()) || "undefined".equalsIgnoreCase(token.trim()))
        {
            return null;
        }
        return token;
    }

    @Override
    public int getOrder()
    {
        return -200;
    }
}
