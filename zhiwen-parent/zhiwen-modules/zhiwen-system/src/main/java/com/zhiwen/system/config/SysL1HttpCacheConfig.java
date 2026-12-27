package com.zhiwen.system.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.zhiwen.common.redis.config.AbstractL1HttpCacheConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * 系统微服务全局 HTTP 读请求 L1 本地缓存配置（复用 AbstractL1HttpCacheConfig 模板）
 */
@Configuration
public class SysL1HttpCacheConfig extends AbstractL1HttpCacheConfig {

    private static volatile SysL1HttpCacheConfig instance;

    public SysL1HttpCacheConfig() {
        instance = this;
    }

    public static Cache<String, String> getCache() {
        return instance != null ? instance.getL1Cache() : null;
    }

    @Override
    protected String resolveCacheKey(HttpServletRequest request) {
        String key = baseGetKey(request);
        if (key == null) {
            return null;
        }
        String uri = request.getRequestURI();
        if (uri.contains("/getInfo") || uri.contains("/profile") || uri.contains("/users/me")) {
            return appendUserKey(key, request, 20, false);
        }
        return key;
    }

    @ControllerAdvice
    public static class SysL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public SysL1HttpCacheAdvice(SysL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
