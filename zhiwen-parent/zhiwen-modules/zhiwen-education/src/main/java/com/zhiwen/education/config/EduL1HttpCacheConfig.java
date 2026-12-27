package com.zhiwen.education.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.zhiwen.common.redis.config.AbstractL1HttpCacheConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * 教育服务全局 HTTP 读请求 L1 本地缓存配置（复用 AbstractL1HttpCacheConfig 模板）
 */
@Configuration
public class EduL1HttpCacheConfig extends AbstractL1HttpCacheConfig {

    private static volatile EduL1HttpCacheConfig instance;

    public EduL1HttpCacheConfig() {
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
        if (uri.contains("/stream/")) {
            return null;
        }
        if (uri.contains("/my") || uri.contains("/me") || uri.contains("/portrait")
                || uri.contains("/sign-records") || uri.contains("/today")) {
            return appendUserKey(key, request, 20, false);
        }
        return key;
    }

    @ControllerAdvice
    public static class EduL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public EduL1HttpCacheAdvice(EduL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
