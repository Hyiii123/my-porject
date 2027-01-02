package com.zhiwen.common.security.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.utils.JwtUtils;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.utils.ip.IpUtils;
import com.zhiwen.common.core.utils.uuid.IdUtils;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.system.api.model.LoginUser;

/**
 * token验证处理
 *
 * @author zhiwen
 */
@Component
public class TokenService
{
    private static final Logger log = LoggerFactory.getLogger(TokenService.class);

    @Autowired
    private RedisService redisService;

    protected static final long MILLIS_SECOND = 1000;

    protected static final long MILLIS_MINUTE = 60 * MILLIS_SECOND;

    private final static long expireTime = CacheConstants.EXPIRATION;

    private final static String ACCESS_TOKEN = CacheConstants.LOGIN_TOKEN_KEY;

    private final static Long MILLIS_MINUTE_TEN = CacheConstants.REFRESH_TIME * MILLIS_MINUTE;

    /**
     * L1 authentication token cache by cacheKey (15 seconds TTL, 10000 capacity)
     */
    private final Cache<String, LoginUser> tokenLocalCache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build();

    /**
     * cacheKey -> rawTokens 反向索引，保证登出或刷新令牌时精确驱逐原始 Token L1 缓存
     */
    private final ConcurrentHashMap<String, Set<String>> cacheKeyToRawTokens = new ConcurrentHashMap<>();

    /**
     * 原始 JWT Token -> LoginUser 的原子单飞 L1 缓存（跳过下游微服务重复 HMAC-SHA512 验签与 Redis GET）
     */
    private final Cache<String, LoginUser> rawTokenLocalCache = Caffeine.newBuilder()
            .maximumSize(10000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .<String, LoginUser>removalListener((rawToken, loginUser, cause) -> {
                if (rawToken != null && loginUser != null && StringUtils.isNotEmpty(loginUser.getToken()))
                {
                    String ck = getTokenKey(loginUser.getToken());
                    Set<String> set = cacheKeyToRawTokens.get(ck);
                    if (set != null)
                    {
                        set.remove(rawToken);
                        if (set.isEmpty())
                        {
                            cacheKeyToRawTokens.remove(ck, set);
                        }
                    }
                }
            })
            .build();


    /**
     * 创建令牌（默认 12 小时）
     */
    public Map<String, Object> createToken(LoginUser loginUser)
    {
        return createToken(loginUser, false);
    }

    /**
     * 创建令牌（支持 7 天免登录）
     */
    public Map<String, Object> createToken(LoginUser loginUser, boolean rememberMe)
    {
        String token = IdUtils.fastUUID();
        Long userId = loginUser.getUserid();
        String userName = loginUser.getUsername();
        loginUser.setToken(token);
        loginUser.setUserid(userId);
        loginUser.setUsername(userName);
        loginUser.setIpaddr(IpUtils.getIpAddr());
        long ttlMinutes = rememberMe ? CacheConstants.REMEMBER_ME_EXPIRATION : expireTime;
        refreshToken(loginUser, ttlMinutes);

        // Jwt存储信息
        Map<String, Object> claimsMap = new HashMap<String, Object>();
        claimsMap.put(SecurityConstants.USER_KEY, token);
        claimsMap.put(SecurityConstants.DETAILS_USER_ID, userId);
        claimsMap.put(SecurityConstants.DETAILS_USERNAME, userName);

        // 接口返回信息
        Map<String, Object> rspMap = new HashMap<String, Object>();
        rspMap.put("access_token", JwtUtils.createToken(claimsMap));
        rspMap.put("expires_in", ttlMinutes);
        rspMap.put("expires_in_seconds", ttlMinutes * 60L);
        rspMap.put("remember_me", rememberMe);
        return rspMap;
    }

    /**
     * 获取用户身份信息
     *
     * @return 用户信息
     */
    public LoginUser getLoginUser()
    {
        return getLoginUser(ServletUtils.getRequest());
    }

    /**
     * 获取用户身份信息
     *
     * @return 用户信息
     */
    public LoginUser getLoginUser(HttpServletRequest request)
    {
        // 获取请求携带的令牌
        String token = SecurityUtils.getToken(request);
        return getLoginUser(token);
    }

    /**
     * 获取用户身份信息
     *
     * @return 用户信息
     */
    public LoginUser getLoginUser(String token)
    {
        LoginUser user = null;
        try
        {
            if (StringUtils.isNotEmpty(token) && !"null".equalsIgnoreCase(token.trim()) && !"undefined".equalsIgnoreCase(token.trim()))
            {
                user = rawTokenLocalCache.getIfPresent(token);
                if (user != null)
                {
                    return user;
                }
                user = rawTokenLocalCache.get(token, raw -> {
                    String userkey = JwtUtils.getUserKey(raw);
                    if (StringUtils.isEmpty(userkey))
                    {
                        return null;
                    }
                    String cacheKey = getTokenKey(userkey);
                    LoginUser cached = tokenLocalCache.getIfPresent(cacheKey);
                    if (cached == null)
                    {
                        cached = tokenLocalCache.get(cacheKey, k -> redisService.getCacheObject(k));
                    }
                    if (cached != null)
                    {
                        cacheKeyToRawTokens.computeIfAbsent(cacheKey, k -> ConcurrentHashMap.newKeySet()).add(raw);
                    }
                    return cached;
                });
                return user;
            }
        }
        catch (Exception e)
        {
            log.error("获取用户信息异常'{}'", e.getMessage());
        }
        return user;
    }

    /**
     * 设置用户身份信息
     */
    public void setLoginUser(LoginUser loginUser)
    {
        if (StringUtils.isNotNull(loginUser) && StringUtils.isNotEmpty(loginUser.getToken()))
        {
            refreshToken(loginUser);
        }
    }

    /**
     * 供 Redis Pub/Sub 监听或单体网关即时驱逐本地 L1 令牌缓存
     */
    public void evictLocalToken(String tokenKey)
    {
        if (StringUtils.isEmpty(tokenKey))
        {
            return;
        }
        String normalizedKey = tokenKey.startsWith(ACCESS_TOKEN) ? tokenKey : getTokenKey(tokenKey);
        tokenLocalCache.invalidate(normalizedKey);
        Set<String> rawTokens = cacheKeyToRawTokens.remove(normalizedKey);
        if (rawTokens != null && !rawTokens.isEmpty())
        {
            rawTokenLocalCache.invalidateAll(rawTokens);
        }
    }

    /**
     * 强制吊销指定用户的全部活跃会话（封号、改密、重置密码、注销场景）
     */
    public void revokeAllUserTokens(Long userId)
    {
        if (userId == null)
        {
            return;
        }
        String indexKey = CacheConstants.USER_TOKENS_KEY + userId;
        try
        {
            Set<Object> tokenKeys = redisService.getCacheSet(indexKey);
            if (tokenKeys != null && !tokenKeys.isEmpty())
            {
                for (Object raw : tokenKeys)
                {
                    if (raw == null) continue;
                    String tk = String.valueOf(raw).replace("\"", "").trim();
                    if (StringUtils.isEmpty(tk)) continue;
                    String fullKey = tk.startsWith(ACCESS_TOKEN) ? tk : getTokenKey(tk);
                    redisService.deleteObject(fullKey);
                    evictLocalToken(fullKey);
                    publishEviction(fullKey);
                }
            }
            redisService.deleteObject(indexKey);
        }
        catch (Exception ex)
        {
            log.warn("批量吊销用户令牌异常 userId={}: {}", userId, ex.getMessage());
        }
    }

    /**
     * 主动广播单个令牌键驱逐（供强退接口调用）
     */
    public void evictAndPublish(String tokenKey)
    {
        if (StringUtils.isEmpty(tokenKey))
        {
            return;
        }
        String fullKey = tokenKey.startsWith(ACCESS_TOKEN) ? tokenKey : getTokenKey(tokenKey);
        redisService.deleteObject(fullKey);
        evictLocalToken(fullKey);
        publishEviction(fullKey);
    }

    private void publishEviction(String fullTokenKey)
    {
        try
        {
            redisService.publish(CacheConstants.TOKEN_EVICT_CHANNEL, fullTokenKey);
        }
        catch (Exception ex)
        {
            log.debug("广播令牌驱逐消息异常: {}", ex.getMessage());
        }
    }

    /**
     * 删除用户缓存信息
     */
    public void delLoginUser(String token)
    {
        if (StringUtils.isNotEmpty(token))
        {
            rawTokenLocalCache.invalidate(token);
            String userkey = JwtUtils.getUserKey(token);
            if (StringUtils.isNotEmpty(userkey))
            {
                String userKey = getTokenKey(userkey);
                try
                {
                    LoginUser existing = redisService.getCacheObject(userKey);
                    if (existing != null && existing.getUserid() != null)
                    {
                        redisService.sRemove(CacheConstants.USER_TOKENS_KEY + existing.getUserid(), userKey);
                    }
                }
                catch (Exception ignored)
                {
                }
                evictLocalToken(userKey);
                redisService.deleteObject(userKey);
                publishEviction(userKey);
            }
        }
    }

    /**
     * 根据已有登录态判断会话目标有效期（12小时普通态 / 7天免登录态，零 Redis Schema 变更兼容全集群）
     */
    public long resolveTtlMinutes(LoginUser loginUser)
    {
        if (loginUser != null && loginUser.getExpireTime() != null && loginUser.getLoginTime() != null)
        {
            long spanMs = loginUser.getExpireTime() - loginUser.getLoginTime();
            if (spanMs > expireTime * MILLIS_MINUTE)
            {
                return CacheConstants.REMEMBER_ME_EXPIRATION;
            }
        }
        return expireTime;
    }

    /**
     * 验证令牌有效期，普通态不足120分钟、7天免登录态不足24小时自动刷新缓存
     *
     * @param loginUser
     */
    public void verifyToken(LoginUser loginUser)
    {
        long expireAt = loginUser.getExpireTime();
        long currentTime = System.currentTimeMillis();
        long ttlMinutes = resolveTtlMinutes(loginUser);
        long refreshThresholdMs = ttlMinutes > expireTime
                ? CacheConstants.REMEMBER_ME_REFRESH_TIME * MILLIS_MINUTE
                : MILLIS_MINUTE_TEN;
        if (expireAt - currentTime <= refreshThresholdMs)
        {
            refreshToken(loginUser, ttlMinutes);
        }
    }

    /**
     * 刷新令牌有效期（自动保留 7 天免登录或 12 小时默认时长）
     *
     * @param loginUser 登录信息
     */
    public void refreshToken(LoginUser loginUser)
    {
        refreshToken(loginUser, resolveTtlMinutes(loginUser));
    }

    /**
     * 按指定分钟数刷新令牌有效期
     *
     * @param loginUser 登录信息
     * @param ttlMinutes 有效时长（分钟）
     */
    public void refreshToken(LoginUser loginUser, long ttlMinutes)
    {
        long effectiveMinutes = ttlMinutes > 0 ? ttlMinutes : expireTime;
        loginUser.setLoginTime(System.currentTimeMillis());
        loginUser.setExpireTime(loginUser.getLoginTime() + effectiveMinutes * MILLIS_MINUTE);
        // 根据uuid将loginUser缓存
        String userKey = getTokenKey(loginUser.getToken());
        redisService.setCacheObject(userKey, loginUser, effectiveMinutes, TimeUnit.MINUTES);
        if (loginUser.getUserid() != null)
        {
            try
            {
                String indexKey = CacheConstants.USER_TOKENS_KEY + loginUser.getUserid();
                redisService.sAdd(indexKey, userKey);
                long targetSeconds = (effectiveMinutes + 5) * 60L;
                long currentExpire = redisService.getExpire(indexKey);
                if (currentExpire < targetSeconds)
                {
                    redisService.expire(indexKey, targetSeconds, TimeUnit.SECONDS);
                }
            }
            catch (Exception ignored)
            {
            }
        }
        if (loginUser != null)
        {
            tokenLocalCache.put(userKey, loginUser);
            Set<String> rawTokens = cacheKeyToRawTokens.get(userKey);
            if (rawTokens != null && !rawTokens.isEmpty())
            {
                for (String raw : rawTokens)
                {
                    rawTokenLocalCache.put(raw, loginUser);
                }
            }
        }
    }

    private String getTokenKey(String token)
    {
        return ACCESS_TOKEN + token;
    }
}
