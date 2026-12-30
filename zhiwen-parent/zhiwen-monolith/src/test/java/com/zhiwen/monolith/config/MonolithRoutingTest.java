package com.zhiwen.monolith.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class MonolithRoutingTest {

    @Test
    void shouldMatchGatewayRoutePriorityExactly() {
        // /as/roles 特例必须先于 /as/** 命中 system
        assertEquals("/__mod/system/roles", MonolithGatewayFilter.resolveModulePath("/as/roles"));
        assertEquals("/__mod/auth/accounts/login", MonolithGatewayFilter.resolveModulePath("/as/accounts/login"));
        assertEquals("/__mod/auth/login", MonolithGatewayFilter.resolveModulePath("/auth/login"));

        // system & legacy /us
        assertEquals("/__mod/system/user/list", MonolithGatewayFilter.resolveModulePath("/system/user/list"));
        assertEquals("/__mod/system/users/me", MonolithGatewayFilter.resolveModulePath("/us/users/me"));

        // file & static /file/profile passthrough
        assertEquals("/profile/2026/01/avatar.png", MonolithGatewayFilter.resolveModulePath("/file/profile/2026/01/avatar.png"));
        assertEquals("/__mod/file/upload", MonolithGatewayFilter.resolveModulePath("/file/upload"));
        assertEquals("/__mod/file/medias", MonolithGatewayFilter.resolveModulePath("/ms/medias"));
        assertNull(MonolithGatewayFilter.resolveModulePath("/profile/2026/01/avatar.png"));

        // /cs/customer-service/** 必须在通用 /cs/** 之前命中 customer
        assertEquals("/__mod/customer/customer-service/faqs", MonolithGatewayFilter.resolveModulePath("/cs/customer-service/faqs"));
        assertEquals("/__mod/customer/interview-bible/list", MonolithGatewayFilter.resolveModulePath("/customer/interview-bible/list"));
        assertEquals("/__mod/customer/admin/stats", MonolithGatewayFilter.resolveModulePath("/customer/admin/stats"));

        // education & trade /admin 不再冲突
        assertEquals("/__mod/education/courses/portal", MonolithGatewayFilter.resolveModulePath("/cs/courses/portal"));
        assertEquals("/__mod/education/admin/courses", MonolithGatewayFilter.resolveModulePath("/cs/admin/courses"));
        assertEquals("/__mod/education/data/overview", MonolithGatewayFilter.resolveModulePath("/ds/data/overview"));
        assertEquals("/__mod/trade/orders", MonolithGatewayFilter.resolveModulePath("/ts/orders"));
        assertEquals("/__mod/trade/admin/orders", MonolithGatewayFilter.resolveModulePath("/ts/admin/orders"));

        // 健康探针直通
        assertNull(MonolithGatewayFilter.resolveModulePath("/health"));
        assertNull(MonolithGatewayFilter.resolveModulePath("/actuator/health"));
    }

    @Test
    void shouldResolveDomainDataSourcePrefixByPackage() {
        assertEquals("customer", MonolithDomainRoutingConfig.resolveDomainPrefix(
                com.zhiwen.customer.controller.CareerController.class));
        assertEquals("education", MonolithDomainRoutingConfig.resolveDomainPrefix(
                com.zhiwen.education.controller.PortalGrowthController.class));
        assertEquals("trade", MonolithDomainRoutingConfig.resolveDomainPrefix(
                com.zhiwen.trade.controller.TradeGrowthController.class));
        assertEquals("system", MonolithDomainRoutingConfig.resolveDomainPrefix(
                com.zhiwen.system.controller.SysUserController.class));
        assertEquals("file", MonolithDomainRoutingConfig.resolveDomainPrefix(
                com.zhiwen.file.controller.MediaController.class));
    }

    @Test
    void shouldIsolatePrivateUsersAndSkipExportsAndTokensInL1Cache() {
        MonolithL1HttpCacheConfig cfg = new MonolithL1HttpCacheConfig();

        // 1. 购物车 / 优惠券 / 菜单路由 / 学习进度 必须按用户严格隔离，且匿名直接跳过
        MockHttpServletRequest cartAnon = new MockHttpServletRequest("GET", "/__mod/trade/carts");
        assertNull(cfg.resolveCacheKey(cartAnon));

        MockHttpServletRequest cartU1 = new MockHttpServletRequest("GET", "/__mod/trade/carts");
        cartU1.addHeader("user_id", "101");
        MockHttpServletRequest cartU2 = new MockHttpServletRequest("GET", "/__mod/trade/carts");
        cartU2.addHeader("user_id", "202");
        assertNotEquals(cfg.resolveCacheKey(cartU1), cfg.resolveCacheKey(cartU2));

        MockHttpServletRequest routersAdmin = new MockHttpServletRequest("GET", "/__mod/system/menu/getRouters");
        routersAdmin.addHeader("user_id", "1");
        MockHttpServletRequest routersUser = new MockHttpServletRequest("GET", "/__mod/system/menu/getRouters");
        routersUser.addHeader("user_id", "202");
        assertNotEquals(cfg.resolveCacheKey(routersAdmin), cfg.resolveCacheKey(routersUser));

        MockHttpServletRequest lessonsU1 = new MockHttpServletRequest("GET", "/__mod/education/lessons/page");
        lessonsU1.addHeader("user_id", "101");
        MockHttpServletRequest lessonsU2 = new MockHttpServletRequest("GET", "/__mod/education/lessons/page");
        lessonsU2.addHeader("user_id", "202");
        assertNotEquals(cfg.resolveCacheKey(lessonsU1), cfg.resolveCacheKey(lessonsU2));

        // 2. 一次性幂等 Token 与 CSV 导出严禁进入 L1 缓存
        MockHttpServletRequest tokenReq = new MockHttpServletRequest("GET", "/__mod/trade/orders/token");
        tokenReq.addHeader("user_id", "101");
        assertNull(cfg.resolveCacheKey(tokenReq));

        MockHttpServletRequest exportOrders = new MockHttpServletRequest("GET", "/__mod/trade/trade-growth/admin/export/orders");
        exportOrders.addHeader("user_id", "1");
        assertNull(cfg.resolveCacheKey(exportOrders));

        MockHttpServletRequest exportCohort = new MockHttpServletRequest("GET", "/__mod/education/admin/institution/cohorts/1/export");
        exportCohort.addHeader("user_id", "1");
        assertNull(cfg.resolveCacheKey(exportCohort));

        // 3. 公开课程大厅匿名共享、登录态按用户隔离
        MockHttpServletRequest portalAnon = new MockHttpServletRequest("GET", "/__mod/education/courses/portal");
        assertNotNull(cfg.resolveCacheKey(portalAnon));
        MockHttpServletRequest portalU1 = new MockHttpServletRequest("GET", "/__mod/education/courses/portal");
        portalU1.addHeader("user_id", "101");
        assertNotEquals(cfg.resolveCacheKey(portalAnon), cfg.resolveCacheKey(portalU1));
    }
}
