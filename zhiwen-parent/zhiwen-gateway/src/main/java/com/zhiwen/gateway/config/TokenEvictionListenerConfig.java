package com.zhiwen.gateway.config;

import com.zhiwen.gateway.filter.AuthFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

/**
 * 网关令牌即时驱逐订阅配置：监听 Redis Pub/Sub auth:token:evict 频道，
 * 实现多网关节点在用户登出/后台强退/封号时的毫秒级 L1 缓存失效同步。
 */
@Configuration
public class TokenEvictionListenerConfig {

    private static final Logger log = LoggerFactory.getLogger(TokenEvictionListenerConfig.class);

    @Bean
    public RedisMessageListenerContainer tokenEvictionListenerContainer(
            RedisConnectionFactory connectionFactory,
            AuthFilter authFilter) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (message, pattern) -> {
            try {
                String tokenKey = new String(message.getBody(), StandardCharsets.UTF_8).replace("\"", "").trim();
                authFilter.evictLocalToken(tokenKey);
            } catch (Exception ex) {
                log.warn("[TokenEvictionListener] 处理令牌驱逐消息异常: {}", ex.getMessage());
            }
        };
        container.addMessageListener(listener, new ChannelTopic(AuthFilter.TOKEN_EVICT_CHANNEL));
        log.info("[Gateway] 已启用 Redis Pub/Sub 令牌即时驱逐监听频道: {}", AuthFilter.TOKEN_EVICT_CHANNEL);
        return container;
    }
}
