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
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import io.jsonwebtoken.Claims;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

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

    public static final String TOKEN_EVICT_CHANNEL = CacheConstants.TOKEN_EVICT_CHANNEL;
    private static final String TRACE_ID_HEADER = "X-Request-Id";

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
     * 原始 JWT Token -> 已核验 Redis LoginUser 主体的 L1 缓存（15秒短 TTL + Redis Pub/Sub 跨节点实时驱逐）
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
            Set<String> rawTokens = tokenKeyToRawTokens.remove(tokenKey);
            if (rawTokens != null && !rawTokens.isEmpty())
            {
                tokenAuthCache.invalidateAll(rawTokens);
            }
            log.info("[AuthFilter] 收到令牌即时驱逐信号，已清除 L1 缓存: {}", tokenKey);
        }
    }

    private static boolean isMalformedPath(String rawPath)
    {
        if (rawPath == null || rawPath.isEmpty())
        {
            return false;
        }
        String lower = rawPath.toLowerCase(Locale.ROOT);
        return lower.contains(";") || lower.contains("..") || lower.contains("%2e")
                || lower.contains("%2f") || lower.contains("%5c") || lower.contains("\\")
                || lower.contains("//") || lower.contains("%00");
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain)
    {
        ServerHttpRequest request = exchange.getRequest();
        String rawPath = request.getURI().getRawPath();
        if (isMalformedPath(rawPath))
        {
            return ServletUtils.webFluxResponseWriter(exchange.getResponse(), "非法请求路径", HttpStatus.BAD_REQUEST);
        }

        ServerHttpRequest.Builder mutate = request.mutate();

        // 透传或生成全链路 X-Request-Id TraceId
        String traceId = request.getHeaders().getFirst(TRACE_ID_HEADER);
        if (StringUtils.isEmpty(traceId) || !traceId.matches("^[A-Za-z0-9._-]{1,64}$"))
        {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        mutate.header(TRACE_ID_HEADER, traceId);
        exchange.getResponse().getHeaders().set(TRACE_ID_HEADER, traceId);

        // 关键安全防线：无条件清除所有外部传入的内部请求头与伪造的用户身份标识
        removeHeader(mutate, SecurityConstants.FROM_SOURCE);
        removeHeader(mutate, SecurityConstants.DETAILS_USER_ID);
        removeHeader(mutate, SecurityConstants.DETAILS_USERNAME);
        removeHeader(mutate, SecurityConstants.USER_KEY);

        String url = request.getURI().getPath();
        boolean isLogout = url.contains("/logout");
        // 登出/强退/封号即时驱逐 L1 缓存并广播跨节点 Pub/Sub 失效信号
        if (isLogout || url.contains("/forceLogout") || url.contains("/changeStatus"))
        {
            String rawToken = getToken(request);
            if (StringUtils.isNotEmpty(rawToken))
            {
                tokenAuthCache.invalidate(rawToken);
                Claims evictClaims = JwtUtils.parseToken(rawToken);
                if (evictClaims != null && isLogout)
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
        // 登出请求不回填 L1 缓存，防止与下游 Redis 删除竞态产生回填窗口
        CachedAuthPrincipal cached = isLogout ? null : tokenAuthCache.getIfPresent(token);
        if (cached != null)
        {
            return proceedWithPrincipal(exchange, chain, mutate, token, cached);
        }
        // 将阻塞 Redis 读迁移到 boundedElastic，严禁阻塞 Netty EventLoop
        return Mono.fromCallable(() -> resolvePrincipal(token, !isLogout))
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(principal -> proceedWithPrincipal(exchange, chain, mutate, token, principal));
    }

    private CachedAuthPrincipal resolvePrincipal(String token, boolean cacheable)
    {
        Claims claims = JwtUtils.parseToken(token);
        if (claims == null)
        {
            return CachedAuthPrincipal.INVALID_TOKEN;
        }
        String userkey = JwtUtils.getUserKey(claims);
        if (StringUtils.isEmpty(userkey))
        {
            return CachedAuthPrincipal.INVALID_CLAIMS;
        }
        String tokenKey = getTokenKey(userkey);
        // 使用 StringRedisTemplate 读取原始 JSON，避免网关无 LoginUser 类触发反序列化失败
        String rawSession = stringRedisTemplate != null ? stringRedisTemplate.opsForValue().get(tokenKey) : null;
        if (StringUtils.isEmpty(rawSession))
        {
            return CachedAuthPrincipal.EXPIRED_SESSION;
        }
        JSONObject sessionJson;
        try
        {
            sessionJson = JSON.parseObject(rawSession);
        }
        catch (Exception ex)
        {
            log.warn("[AuthFilter] 解析 Redis 会话JSON失败: {}", ex.getMessage());
            return CachedAuthPrincipal.INVALID_CLAIMS;
        }
        String redisUserId = sessionJson != null ? sessionJson.getString("userid") : null;
        String redisUsername = sessionJson != null ? sessionJson.getString("username") : null;
        if (StringUtils.isEmpty(redisUserId) || StringUtils.isEmpty(redisUsername))
        {
            return CachedAuthPrincipal.EXPIRED_SESSION;
        }
        // 关键安全校验：强制核对 JWT Claims 与 Redis LoginUser 主体一致，杜绝伪造 Claims 污染/盗读管理员 L1 缓存
        String claimUserId = JwtUtils.getUserId(claims);
        String claimUsername = JwtUtils.getUserName(claims);
        if (!redisUserId.equals(claimUserId) || !redisUsername.equals(claimUsername))
        {
            log.warn("[AuthFilter] 拦截到 JWT Claims 与 Redis LoginUser 不一致: claimUid={}, redisUid={}",
                    claimUserId, redisUserId);
            return CachedAuthPrincipal.INVALID_CLAIMS;
        }
        CachedAuthPrincipal principal = new CachedAuthPrincipal(
                tokenKey,
                ServletUtils.urlEncode(userkey),
                ServletUtils.urlEncode(redisUserId),
                ServletUtils.urlEncode(redisUsername),
                null);
        if (cacheable)
        {
            tokenKeyToRawTokens.computeIfAbsent(tokenKey, k -> ConcurrentHashMap.newKeySet()).add(token);
            tokenAuthCache.put(token, principal);
        }
        return principal;
    }

    private Mono<Void> proceedWithPrincipal(ServerWebExchange exchange, GatewayFilterChain chain,
            ServerHttpRequest.Builder mutate, String token, CachedAuthPrincipal principal)
    {
        if (principal == null || !principal.isValid())
        {
            tokenAuthCache.invalidate(token);
            return unauthorizedResponse(exchange, principal != null ? principal.errorMsg : "令牌验证失败");
        }
        mutate.header(SecurityConstants.USER_KEY, principal.encodedUserKey);
        mutate.header(SecurityConstants.DETAILS_USER_ID, principal.encodedUserId);
        mutate.header(SecurityConstants.DETAILS_USERNAME, principal.encodedUsername);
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
