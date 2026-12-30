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
        // 严禁缓存在线会话、导出、解锁与内部登录态查询
        if (uri.contains("/export") || uri.contains("/unlock/")
                || uri.contains("/online/") || uri.contains("/internal/")
                || uri.startsWith("/user/info/")) {
            return null;
        }
        // 仅字典与公开参数配置允许匿名共享；菜单路由(/menu/getRouters)与含 DataScope 列表全部按用户严格隔离
        boolean isPublicShared = uri.startsWith("/dict/data/type/") || uri.startsWith("/config/configKey/");
        if (isPublicShared && isAnonymousRequest(request)) {
            return key;
        }
        return appendUserKey(key, request, 24, true);
    }

    @ControllerAdvice
    public static class SysL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public SysL1HttpCacheAdvice(SysL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
