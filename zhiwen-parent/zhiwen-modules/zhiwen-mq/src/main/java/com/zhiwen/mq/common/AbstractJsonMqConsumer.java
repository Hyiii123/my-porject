package com.zhiwen.mq.common;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * RocketMQ JSON 消息消费模板方法基类：统一收口日志、毒丸反序列化保护与异常重投策略
 */
public abstract class AbstractJsonMqConsumer implements RocketMQListener<String> {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    @Override
    public final void onMessage(String message) {
        log.info("【Zhiwen-MQ消息中枢-{}】收到{}: {}", domainLabel(), messageLabel(), message);
        JSONObject data;
        try {
            data = JSON.parseObject(message);
        } catch (Exception ex) {
            log.warn("【Zhiwen-MQ消息中枢-{}】{}无法反序列化为 JSON, 丢弃避免毒化重试队列: {}",
                    domainLabel(), messageLabel(), ex.getMessage());
            return;
        }
        if (data == null) {
            return;
        }
        try {
            handle(data, message);
        } catch (Exception e) {
            log.error("【Zhiwen-MQ消息中枢-{}】处理{}异常, message={}", domainLabel(), messageLabel(), message, e);
            if (rethrowOnFailure()) {
                throw new RuntimeException("处理" + messageLabel() + "异常", e);
            }
        }
    }

    protected abstract String domainLabel();

    protected abstract String messageLabel();

    protected boolean rethrowOnFailure() {
        return false;
    }

    protected abstract void handle(JSONObject data, String rawMessage) throws Exception;
}
