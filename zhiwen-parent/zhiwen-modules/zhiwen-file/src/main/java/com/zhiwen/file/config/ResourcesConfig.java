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

    /**
     * 开启受控跨域（禁止 wildcard "*" 放大防盗链风险）
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping(localFilePrefix + "/**")
                .allowedOrigins(
                        "https://zhiwenedu.online",
                        "https://study.zhiwenedu.online",
                        "https://admin.zhiwenedu.online",
                        "http://47.121.28.132:18081",
                        "http://47.121.28.132:18082",
                        "http://localhost:18081",
                        "http://localhost:18082")
                .allowedMethods("GET", "HEAD");
    }
}
