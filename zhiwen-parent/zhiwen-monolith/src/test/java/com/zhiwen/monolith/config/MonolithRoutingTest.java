package com.zhiwen.monolith.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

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
}
