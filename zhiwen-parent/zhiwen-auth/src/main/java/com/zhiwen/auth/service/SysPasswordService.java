package com.zhiwen.auth.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.system.api.model.LoginUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.constant.Constants;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.utils.SecurityUtils;

/**
 * 登录密码方法
 *
 * @author zhiwen
 */
@Component
public class SysPasswordService
{
    /** 进程级随机盐，仅用于构造内存态已验密单向 SHA-256 摘要，不存明文密码 */
    private static final String PROCESS_PEPPER;

    static
    {
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        PROCESS_PEPPER = Base64.getEncoder().encodeToString(bytes);
    }

    /**
     * 已通过完整 BCrypt 校验的短时单向摘要缓存（60s TTL、绑定数据库当前 BCrypt 哈希，改密即自动失效；错误密码绝不入缓存）
     */
    private final Cache<String, Boolean> verifiedDigestCache = Caffeine.newBuilder()
            .maximumSize(2000)
            .expireAfterWrite(60, TimeUnit.SECONDS)
            .build();

    @Autowired
    private RedisService redisService;

    private int maxRetryCount = CacheConstants.PASSWORD_MAX_RETRY_COUNT;

    private Long lockTime = CacheConstants.PASSWORD_LOCK_TIME;

    @Autowired
    private SysRecordLogService recordLogService;

    /**
     * 登录账户密码错误次数缓存键名
     *
     * @param username 用户名
     * @return 缓存键key
     */
    private String getCacheKey(String username)
    {
        return CacheConstants.PWD_ERR_CNT_KEY + username;
    }

    public void validate(LoginUser user, String password)
    {
        String username = user.getUsername();
        String cacheKey = getCacheKey(username);
        Integer retryCount = redisService.getCacheObject(cacheKey);
        if (retryCount != null && retryCount >= maxRetryCount)
        {
            String errMsg = String.format("密码输入错误%s次，帐户锁定%s分钟", maxRetryCount, lockTime);
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, errMsg);
            throw new ServiceException(errMsg);
        }

        if (!matches(user, password))
        {
            long attempts = redisService.increment(cacheKey, lockTime, TimeUnit.MINUTES);
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, String.format("密码输入错误%s次", attempts));
            if (attempts >= maxRetryCount)
            {
                throw new ServiceException(String.format("密码输入错误%s次，帐户锁定%s分钟", maxRetryCount, lockTime));
            }
            throw new ServiceException("用户不存在/密码错误");
        }
        else if (retryCount != null && retryCount > 0)
        {
            clearLoginRecordCache(username);
        }
    }

    public boolean matches(LoginUser user, String rawPassword)
    {
        String storedHash = user.getPassword();
        if (storedHash == null || rawPassword == null)
        {
            return false;
        }
        String digestKey = buildVerifiedDigestKey(user.getUsername(), storedHash, rawPassword);
        if (digestKey != null && Boolean.TRUE.equals(verifiedDigestCache.getIfPresent(digestKey)))
        {
            return true;
        }
        boolean matched = SecurityUtils.matchesPassword(rawPassword, storedHash);
        if (matched && digestKey != null)
        {
            verifiedDigestCache.put(digestKey, Boolean.TRUE);
        }
        return matched;
    }

    private String buildVerifiedDigestKey(String username, String storedHash, String rawPassword)
    {
        try
        {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String payload = PROCESS_PEPPER + '\0' + (username != null ? username : "") + '\0' + storedHash + '\0' + rawPassword;
            byte[] hash = md.digest(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        }
        catch (Exception ignored)
        {
            return null;
        }
    }

    public void clearLoginRecordCache(String loginName)
    {
        if (redisService.hasKey(getCacheKey(loginName)))
        {
            redisService.deleteObject(getCacheKey(loginName));
        }
    }
}
