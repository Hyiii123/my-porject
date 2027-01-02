package com.zhiwen.customer.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.zhiwen.common.redis.config.AbstractL1HttpCacheConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * 智能客服与面试微服务全局 HTTP 读请求 L1 本地缓存配置（默认按用户隔离，严防跨用户泄漏）
 */
@Configuration
public class CustomerL1HttpCacheConfig extends AbstractL1HttpCacheConfig {

    private static volatile CustomerL1HttpCacheConfig instance;

    public CustomerL1HttpCacheConfig() {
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
        if (uri.contains("/stream") || uri.contains("/export") || uri.contains("/mastery")
                || uri.contains("/recordings") || uri.contains("/interview-bible")
                || uri.contains("/knowledge-bank") || uri.contains("/ocr") || uri.contains("/interview/tts")
                || uri.contains("/study-hub") || uri.contains("/admin/") || uri.contains("/session/")
                || uri.contains("/career") || uri.contains("/oj/submissions")
                || uri.contains("/oj/stats") || uri.contains("/admin/interview-ops")) {
            return null;
        }
        boolean isPublicShared = uri.startsWith("/faq/public")
                || uri.startsWith("/question-bank/")
                || uri.startsWith("/interview-experience/")
                || uri.startsWith("/oj/problems");
        return isPublicShared ? key : appendUserKey(key, request, 24, true);
    }

    @ControllerAdvice
    public static class CustomerL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public CustomerL1HttpCacheAdvice(CustomerL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
