package com.zhiwen.monolith;

import com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration;
import com.baomidou.mybatisplus.autoconfigure.MybatisPlusLanguageDriverAutoConfiguration;
import com.zhiwen.common.security.config.ApplicationConfig;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.config.CustomerSessionProperties;
import com.zhiwen.monolith.config.MonolithIgnoreWhiteProperties;
import org.apache.rocketmq.spring.autoconfigure.RocketMQAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAudioSpeechAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiAudioTranscriptionAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiEmbeddingAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiImageAutoConfiguration;
import org.springframework.ai.model.openai.autoconfigure.OpenAiModerationAutoConfiguration;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * 智问学伴 2C2G 模块化单体版启动入口。
 *
 * <p>单 JVM 进程合并装配 auth / system / education / trade / customer / file / agent
 * 与内置网关鉴权、路由重写、进程内事件调度，去除 Nacos / Gateway / RocketMQ / 常驻 AI 容器，
 * 将整站常驻内存压降至 2GB 服务器充裕运行区间，同时 100% 复用微服务版业务代码与五库表结构。</p>
 */
@SpringBootApplication(
        exclude = {
                DataSourceAutoConfiguration.class,
                DataSourceTransactionManagerAutoConfiguration.class,
                JdbcTemplateAutoConfiguration.class,
                MybatisPlusAutoConfiguration.class,
                MybatisPlusLanguageDriverAutoConfiguration.class,
                RocketMQAutoConfiguration.class,
                OpenAiChatAutoConfiguration.class,
                OpenAiImageAutoConfiguration.class,
                OpenAiAudioSpeechAutoConfiguration.class,
                OpenAiAudioTranscriptionAutoConfiguration.class,
                OpenAiEmbeddingAutoConfiguration.class,
                OpenAiModerationAutoConfiguration.class
        },
        excludeName = {
                "com.zhiwen.common.core.config.MybatisPlusConfig",
                "org.springframework.cloud.openfeign.FeignAutoConfiguration",
                "org.springframework.cloud.openfeign.loadbalancer.FeignLoadBalancerAutoConfiguration",
                "org.springframework.cloud.client.loadbalancer.LoadBalancerAutoConfiguration",
                "org.springframework.cloud.client.loadbalancer.reactive.LoadBalancerBeanPostProcessorAutoConfiguration",
                "org.springframework.cloud.client.loadbalancer.reactive.ReactorLoadBalancerClientAutoConfiguration",
                "org.springframework.cloud.loadbalancer.config.BlockingLoadBalancerClientAutoConfiguration"
        }
)
@ComponentScan(
        basePackages = {
                "com.zhiwen.monolith",
                "com.zhiwen.auth",
                "com.zhiwen.system",
                "com.zhiwen.education",
                "com.zhiwen.trade",
                "com.zhiwen.customer",
                "com.zhiwen.file"
        },
        excludeFilters = {
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = {
                                "com\\.zhiwen\\.auth\\.ZhiwenAuthApplication",
                                "com\\.zhiwen\\.system\\.ZhiwenSystemApplication",
                                "com\\.zhiwen\\.education\\.ZhiwenEducationApplication",
                                "com\\.zhiwen\\.trade\\.ZhiwenTradeApplication",
                                "com\\.zhiwen\\.customer\\.ZhiwenCustomerApplication",
                                "com\\.zhiwen\\.file\\.ZhiwenFileApplication",
                                "com\\.zhiwen\\.system\\.config\\.SysL1HttpCacheConfig(\\$.*)?",
                                "com\\.zhiwen\\.education\\.config\\.EduL1HttpCacheConfig(\\$.*)?",
                                "com\\.zhiwen\\.trade\\.config\\.TradeL1HttpCacheConfig(\\$.*)?",
                                "com\\.zhiwen\\.customer\\.config\\.CustomerL1HttpCacheConfig(\\$.*)?",
                                "com\\.zhiwen\\.common\\.core\\.config\\.MybatisPlusConfig",
                                "com\\.zhiwen\\.file\\.config\\.MinioConfig",
                                "com\\.zhiwen\\.file\\.service\\.(MinioSysFileServiceImpl|FastDfsSysFileServiceImpl)",
                                "com\\.zhiwen\\.system\\.api\\.factory\\..*",
                                "com\\.zhiwen\\.education\\.api\\.factory\\..*"
                        }
                )
        }
)
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableAsync
@EnableScheduling
@EnableTransactionManagement
@EnableConfigurationProperties({
        CustomerAiProperties.class,
        CustomerSessionProperties.class,
        MonolithIgnoreWhiteProperties.class
})
@Import(ApplicationConfig.class)
public class ZhiwenMonolithApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhiwenMonolithApplication.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  智问学伴 2C2G 模块化单体版启动成功  ლ(´ڡ`ლ)ﾞ");
    }

    /**
     * 规避 MyBatis-Plus 3.5.6 在 Spring Boot 3.2 下因 auto-ddl 未启用返回 NullBean 触发的 Runner 类型异常。
     */
    @Bean
    public ApplicationRunner ddlApplicationRunner() {
        return args -> {};
    }
}
