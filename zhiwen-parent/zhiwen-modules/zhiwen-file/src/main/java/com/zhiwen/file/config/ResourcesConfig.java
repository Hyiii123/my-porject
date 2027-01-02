package com.zhiwen.file.config;

import java.io.File;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 通用映射配置
 *
 * @author zhiwen
 */
@Configuration
public class ResourcesConfig implements WebMvcConfigurer
{
    /**
     * 上传文件存储在本地的根路径
     */
    @Value("${file.path}")
    private String localFilePath;

    /**
     * 资源映射路径 前缀
     */
    @Value("${file.prefix}")
    public String localFilePrefix;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry)
    {
        /** 本地文件上传路径 */
        registry.addResourceHandler(localFilePrefix + "/**")
                .addResourceLocations("file:" + localFilePath + File.separator);
    }

    @Value("${zhiwen.security.cors.allowed-origins:https://zhiwenedu.online,https://www.zhiwenedu.online,https://study.zhiwenedu.online,https://admin.zhiwenedu.online,http://localhost:18081,http://localhost:18082}")
    private String allowedOriginsConfig;

    /**
     * 开启受控跨域（通过配置外部化，严禁在源码硬编码公网 IP 或通配符 "*"）
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        String[] origins = java.util.Arrays.stream(
                (allowedOriginsConfig == null ? "" : allowedOriginsConfig).split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty() && !"*".equals(s))
                .toArray(String[]::new);
        if (origins.length > 0) {
            registry.addMapping(localFilePrefix + "/**")
                    .allowedOrigins(origins)
                    .allowedMethods("GET", "HEAD");
        }
    }
}
