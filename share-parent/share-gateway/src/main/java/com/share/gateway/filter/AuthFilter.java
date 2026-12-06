package com.share.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import com.share.common.core.constant.CacheConstants;
import com.share.common.core.constant.HttpStatus;
import com.share.common.core.constant.SecurityConstants;
import com.share.common.core.constant.TokenConstants;
import com.share.common.core.utils.JwtUtils;
import com.share.common.core.utils.ServletUtils;
import com.share.common.core.utils.StringUtils;
import com.share.common.redis.service.RedisService;
import com.share.gateway.config.properties.IgnoreWhiteProperties;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.TimeUnit;
import io.jsonwebtoken.Claims;
import org.springframework.data.redis.core.StringRedisTemplate;
import reactor.core.publisher.Mono;

/**
 * 网关鉴权
 *
 * @author share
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

    /**
     * 网关层 L1 鉴权令牌本地极速缓存（5秒短 TTL + Redis Pub/Sub 跨节点实时驱逐，消除登出/封号延迟窗口）
     */
    private final Cache<String, Boolean> tokenLoginCache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(5, TimeUnit.SECONDS)
            .build();

    public void evictLocalToken(String tokenKey)
    {
        if (StringUtils.isNotEmpty(tokenKey))
        {
            tokenLoginCache.invalidate(tokenKey);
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
                Claims evictClaims = JwtUtils.parseToken(rawToken);
                if (evictClaims != null)
                {
                    String evictKey = getTokenKey(JwtUtils.getUserKey(evictClaims));
                    tokenLoginCache.invalidate(evictKey);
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
        Claims claims = JwtUtils.parseToken(token);
        if (claims == null)
        {
            return unauthorizedResponse(exchange, "令牌已过期或验证不正确！");
        }
        String userkey = JwtUtils.getUserKey(claims);
        String tokenKey = getTokenKey(userkey);
        Boolean islogin = tokenLoginCache.getIfPresent(tokenKey);
        if (islogin == null)
        {
            islogin = redisService.hasKey(tokenKey);
            if (Boolean.TRUE.equals(islogin))
            {
                tokenLoginCache.put(tokenKey, true);
            }
        }
        if (!Boolean.TRUE.equals(islogin))
        {
            return unauthorizedResponse(exchange, "登录状态已过期");
        }
        String userid = JwtUtils.getUserId(claims);
        String username = JwtUtils.getUserName(claims);
        if (StringUtils.isEmpty(userid) || StringUtils.isEmpty(username))
        {
            return unauthorizedResponse(exchange, "令牌验证失败");
        }

        // 设置用户信息到请求
        addHeader(mutate, SecurityConstants.USER_KEY, userkey);
        addHeader(mutate, SecurityConstants.DETAILS_USER_ID, userid);
        addHeader(mutate, SecurityConstants.DETAILS_USERNAME, username);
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
