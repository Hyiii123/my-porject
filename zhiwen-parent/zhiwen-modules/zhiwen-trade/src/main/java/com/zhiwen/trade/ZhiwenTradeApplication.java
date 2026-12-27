package com.zhiwen.trade;

import com.zhiwen.common.security.annotation.EnableCustomConfig;
import com.zhiwen.common.security.annotation.EnableRyFeignClients;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** 智问学伴交易、优惠券和订单服务。 */
@EnableCustomConfig
@EnableRyFeignClients
@SpringBootApplication
public class ZhiwenTradeApplication {
    public static void main(String[] args) {
        SpringApplication.run(ZhiwenTradeApplication.class, args);
        System.out.println("(♥◠‿◠)ﾉﾞ  交易业务服务启动成功  ლ(´ڡ`ლ)ﾞ");
    }
}
