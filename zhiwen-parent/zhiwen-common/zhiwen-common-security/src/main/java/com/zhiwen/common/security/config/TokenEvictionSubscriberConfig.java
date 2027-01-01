package com.zhiwen.common.security.config;

import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.security.service.TokenService;

/**
 * 下游业务微服务统一订阅 Redis Pub/Sub auth:token:evict 频道，
 * 确保登出/强退/封号/改密时全部实例毫秒级清理 TokenService 本地 L1 缓存。
 */
@Configuration
@ConditionalOnClass(RedisMessageListenerContainer.class)
@ConditionalOnBean(RedisConnectionFactory.class)
public class TokenEvictionSubscriberConfig
{
    private static final Logger log = LoggerFactory.getLogger(TokenEvictionSubscriberConfig.class);

    @Bean
    public RedisMessageListenerContainer commonTokenEvictionListenerContainer(
            RedisConnectionFactory connectionFactory,
            TokenService tokenService)
    {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (message, pattern) -> {
            try
            {
                String tokenKey = new String(message.getBody(), StandardCharsets.UTF_8).replace("\"", "").trim();
                tokenService.evictLocalToken(tokenKey);
            }
            catch (Exception ex)
            {
                log.debug("[TokenEvictionSubscriber] 处理令牌驱逐消息异常: {}", ex.getMessage());
            }
        };
        container.addMessageListener(listener, new ChannelTopic(CacheConstants.TOKEN_EVICT_CHANNEL));
        log.info("[Security] 已启用下游 L1 令牌即时驱逐订阅频道: {}", CacheConstants.TOKEN_EVICT_CHANNEL);
        return container;
    }
}
