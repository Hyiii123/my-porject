package com.zhiwen.customer;

import com.zhiwen.common.security.annotation.EnableCustomConfig;
import com.zhiwen.common.security.annotation.EnableRyFeignClients;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.config.CustomerSessionProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 客服服务启动类。
 *
 * <p>客服服务是增量业务模块，独立使用 zhiwen_customer 数据库，
 * 不会改写底座已有业务表。</p>
 */
@EnableScheduling
@EnableCustomConfig
@EnableRyFeignClients
@EnableConfigurationProperties({CustomerAiProperties.class, CustomerSessionProperties.class})
@SpringBootApplication
public class ZhiwenCustomerApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhiwenCustomerApplication.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  客服服务启动成功  ლ(´ڡ`ლ)ﾞ");
    }
}
