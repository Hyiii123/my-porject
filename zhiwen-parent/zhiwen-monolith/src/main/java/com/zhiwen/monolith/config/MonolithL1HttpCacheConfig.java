package com.zhiwen.monolith.config;

import com.zhiwen.common.redis.config.AbstractL1HttpCacheConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ControllerAdvice;

/**
 * 单体统一 L1 HTTP 读缓存配置（2C2G 紧凑容量 500 条 / 15s TTL）。
 *
 * <p>替代原 4 个微服务各自的 L1HttpCacheConfig，按 /__mod/{domain} 分域实施隔离策略，
 * 严防客服/面试/学习/订单等私有态接口发生跨用户串读。</p>
 */
@Configuration
public class MonolithL1HttpCacheConfig extends AbstractL1HttpCacheConfig {

    public MonolithL1HttpCacheConfig() {
        super(500, 15);
    }

    @Override
    protected String resolveCacheKey(HttpServletRequest request) {
        String key = baseGetKey(request);
        if (key == null) {
            return null;
        }
        String uri = request.getRequestURI();
        if (uri == null || !uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/")) {
            return null;
        }

        // 1. Customer 领域：默认强按用户隔离，高敏/动态接口直接跳过缓存
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/customer/")) {
            if (uri.contains("/stream") || uri.contains("/mastery")
                    || uri.contains("/recordings") || uri.contains("/interview-bible")
                    || uri.contains("/knowledge-bank") || uri.contains("/ocr")
                    || uri.contains("/study-hub") || uri.contains("/career")
                    || uri.contains("/oj/submissions") || uri.contains("/oj/stats")
                    || uri.contains("/admin/interview-ops")) {
                return null;
            }
            String sub = uri.substring((MonolithWebConfig.INTERNAL_PREFIX + "/customer").length());
            boolean isPublicShared = sub.startsWith("/faq/public")
                    || sub.startsWith("/question-bank/")
                    || sub.startsWith("/interview-experience/")
                    || sub.startsWith("/oj/problems");
            return isPublicShared ? key : appendUserKey(key, request, 24, true);
        }

        // 2. Education 领域
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/education/")) {
            if (uri.contains("/stream/")) {
                return null;
            }
            if (uri.contains("/my") || uri.contains("/me") || uri.contains("/portrait")
                    || uri.contains("/sign-records") || uri.contains("/today")) {
                return appendUserKey(key, request, 20, false);
            }
            return key;
        }

        // 3. System 领域
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/system/")) {
            if (uri.contains("/getInfo") || uri.contains("/profile") || uri.contains("/users/me")) {
                return appendUserKey(key, request, 20, false);
            }
            return key;
        }

        // 4. Trade 领域
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/trade/")) {
            if (uri.contains("/my") || uri.contains("/me") || uri.contains("/orders")) {
                return appendUserKey(key, request, 20, false);
            }
            return key;
        }

        // Auth / File 等不进入 L1 HTTP 缓存
        return null;
    }

    @ControllerAdvice
    public static class MonolithL1HttpCacheAdvice extends AbstractL1HttpCacheAdvice {
        public MonolithL1HttpCacheAdvice(MonolithL1HttpCacheConfig owner) {
            super(owner);
        }
    }
}
