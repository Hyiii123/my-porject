package com.zhiwen.trade.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.zhiwen.common.redis.config.AbstractL1HttpCacheConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * 交易与营销微服务全局 HTTP 读请求 L1 本地缓存配置（复用 AbstractL1HttpCacheConfig 模板）
 */
@Configuration
public class TradeL1HttpCacheConfig extends AbstractL1HttpCacheConfig {

    private static volatile TradeL1HttpCacheConfig instance;

    public TradeL1HttpCacheConfig() {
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
        if (uri.contains("/my") || uri.contains("/me") || uri.contains("/orders")) {
            return appendUserKey(key, request, 20, false);
        }
        return key;
    }

    @ControllerAdvice
    public static class TradeL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public TradeL1HttpCacheAdvice(TradeL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
