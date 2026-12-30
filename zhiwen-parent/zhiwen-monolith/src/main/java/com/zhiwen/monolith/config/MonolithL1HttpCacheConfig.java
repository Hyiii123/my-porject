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

        // 1. Customer 领域：默认强按用户隔离，高敏/动态/导出接口直接跳过缓存
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/customer/")) {
            if (uri.contains("/stream") || uri.contains("/export") || uri.contains("/mastery")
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

        // 2. Education 领域：仅纯公共目录允许匿名共享，所有个人学习/考试/推荐/管理列表均按用户严格隔离
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/education/")) {
            if (uri.contains("/stream/") || uri.contains("/export")
                    || uri.contains("/internal/") || uri.contains("/checkName")
                    || uri.contains("/checkBeforeUpShelf") || uri.contains("/generator")) {
                return null;
            }
            String sub = uri.substring((MonolithWebConfig.INTERNAL_PREFIX + "/education").length());
            boolean isPublicShared = sub.startsWith("/categorys/") || sub.startsWith("/categories/")
                    || sub.equals("/courses/page") || sub.equals("/courses/statistics") || sub.equals("/courses/stats")
                    || sub.equals("/courses/portal") || sub.startsWith("/courses/ranking/")
                    || sub.startsWith("/courses/baseInfo/") || sub.startsWith("/courses/teachers")
                    || sub.startsWith("/courses/catas/") || sub.startsWith("/courses/catalogs/")
                    || sub.startsWith("/courses/simpleInfo/") || sub.equals("/banners")
                    || sub.startsWith("/growth/reviews/") || sub.startsWith("/growth/certificates/verify/")
                    || sub.equals("/growth/search") || sub.equals("/boards/seasons/list")
                    || sub.startsWith("/courses/ai/market/trends") || sub.startsWith("/courses/ai/tools/catalog")
                    || sub.startsWith("/courses/ai/ragas/benchmark") || sub.startsWith("/courses/recommendations/evals/metrics");
            if (isPublicShared && isAnonymousRequest(request)) {
                return key;
            }
            return appendUserKey(key, request, 24, true);
        }

        // 3. System 领域：菜单路由(/menu/getRouters)及含 DataScope 列表必须按用户隔离
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/system/")) {
            if (uri.contains("/export") || uri.contains("/unlock/")
                    || uri.contains("/online/") || uri.contains("/internal/")
                    || uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/system/user/info/")) {
                return null;
            }
            String sub = uri.substring((MonolithWebConfig.INTERNAL_PREFIX + "/system").length());
            boolean isPublicShared = sub.startsWith("/dict/data/type/") || sub.startsWith("/config/configKey/");
            if (isPublicShared && isAnonymousRequest(request)) {
                return key;
            }
            return appendUserKey(key, request, 24, true);
        }

        // 4. Trade 领域：严禁缓存幂等 Token 与 CSV 导出；购物车/优惠券/订单/退款全部按用户严格隔离
        if (uri.startsWith(MonolithWebConfig.INTERNAL_PREFIX + "/trade/")) {
            if (uri.contains("/token") || uri.contains("/idempotency-token")
                    || uri.contains("/export") || uri.contains("/status")
                    || uri.contains("/next") || uri.contains("/prePlaceOrder")
                    || uri.contains("/internal/")) {
                return null;
            }
            String sub = uri.substring((MonolithWebConfig.INTERNAL_PREFIX + "/trade").length());
            boolean isPublicShared = sub.startsWith("/trade-growth/plans") || sub.startsWith("/pay/channels");
            if (isPublicShared && isAnonymousRequest(request)) {
                return key;
            }
            return appendUserKey(key, request, 24, true);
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
