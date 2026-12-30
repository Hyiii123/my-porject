package com.zhiwen.monolith.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 单体 MVC 路径隔离与全局跨域配置。
 *
 * <p>通过按包自动挂载内部前缀 /__mod/{domain}，在零修改各微服务 Controller @RequestMapping 的前提下，
 * 彻底消除 /admin、/internal 等同名路由冲突；外部 HTTP 请求统一由 MonolithGatewayFilter 按
 * 原 Spring Cloud Gateway 路由表重写分发至对应内部前缀。</p>
 */
@Configuration
public class MonolithWebConfig implements WebMvcConfigurer {

    public static final String INTERNAL_PREFIX = "/__mod";

    @Override
    public void configurePathMatch(PathMatchConfigurer configurer) {
        configurer.addPathPrefix(INTERNAL_PREFIX + "/auth", HandlerTypePredicate.forBasePackage("com.zhiwen.auth"));
        configurer.addPathPrefix(INTERNAL_PREFIX + "/system", HandlerTypePredicate.forBasePackage("com.zhiwen.system"));
        configurer.addPathPrefix(INTERNAL_PREFIX + "/education", HandlerTypePredicate.forBasePackage("com.zhiwen.education"));
        configurer.addPathPrefix(INTERNAL_PREFIX + "/trade", HandlerTypePredicate.forBasePackage("com.zhiwen.trade"));
        configurer.addPathPrefix(INTERNAL_PREFIX + "/customer", HandlerTypePredicate.forBasePackage("com.zhiwen.customer"));
        configurer.addPathPrefix(INTERNAL_PREFIX + "/file", HandlerTypePredicate.forBasePackage("com.zhiwen.file"));
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("*")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
