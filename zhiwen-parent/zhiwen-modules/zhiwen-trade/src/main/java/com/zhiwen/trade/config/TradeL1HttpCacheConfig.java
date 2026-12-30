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
        // 严禁缓存一次性幂等 Token、实时状态轮询、CSV 导出、预下单计算与内部调用
        if (uri.contains("/token") || uri.contains("/idempotency-token")
                || uri.contains("/export") || uri.contains("/status")
                || uri.contains("/next") || uri.contains("/prePlaceOrder")
                || uri.contains("/internal/")) {
            return null;
        }
        // 仅明确无用户状态的公共接口允许匿名共享；其余全部按用户严格隔离，杜绝购物车/优惠券/订单/退款跨用户串读
        boolean isPublicShared = uri.startsWith("/trade-growth/plans") || uri.startsWith("/pay/channels");
        if (isPublicShared && isAnonymousRequest(request)) {
            return key;
        }
        return appendUserKey(key, request, 24, true);
    }

    @ControllerAdvice
    public static class TradeL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public TradeL1HttpCacheAdvice(TradeL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
