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
        // 严禁缓存 SSE 流、CSV 导出、内部调用及动态校验接口
        if (uri.contains("/stream/") || uri.contains("/export")
                || uri.contains("/internal/") || uri.contains("/checkName")
                || uri.contains("/checkBeforeUpShelf") || uri.contains("/generator")) {
            return null;
        }
        // 仅纯公共只读目录/公开榜单允许匿名共享；已登录态及一切学情/课表/考试/个性化推荐接口全部按用户严格隔离
        boolean isPublicShared = uri.startsWith("/categorys/") || uri.startsWith("/categories/")
                || uri.equals("/courses/page") || uri.equals("/courses/statistics") || uri.equals("/courses/stats")
                || uri.equals("/courses/portal") || uri.startsWith("/courses/ranking/")
                || uri.startsWith("/courses/baseInfo/") || uri.startsWith("/courses/teachers")
                || uri.startsWith("/courses/catas/") || uri.startsWith("/courses/catalogs/")
                || uri.startsWith("/courses/simpleInfo/") || uri.equals("/banners")
                || uri.startsWith("/growth/reviews/") || uri.startsWith("/growth/certificates/verify/")
                || uri.equals("/growth/search") || uri.equals("/boards/seasons/list")
                || uri.startsWith("/courses/ai/market/trends") || uri.startsWith("/courses/ai/tools/catalog")
                || uri.startsWith("/courses/ai/ragas/benchmark") || uri.startsWith("/courses/recommendations/evals/metrics");
        if (isPublicShared && isAnonymousRequest(request)) {
            return key;
        }
        return appendUserKey(key, request, 24, true);
    }

    @ControllerAdvice
    public static class EduL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public EduL1HttpCacheAdvice(EduL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
