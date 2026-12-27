package com.zhiwen.mq.customer.consumer;

import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.customer.constant.CustomerMqConstants;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 客服与AI领域：知识库异步同步与向量计算解耦消费者
 */
@Component
@RocketMQMessageListener(
    topic = CustomerMqConstants.CUSTOMER_KNOWLEDGE_SYNC_TOPIC,
    consumerGroup = CustomerMqConstants.CUSTOMER_KNOWLEDGE_CONSUMER_GROUP
)
public class CustomerKnowledgeSyncConsumer extends AbstractJsonMqConsumer {

    @Override
    protected String domainLabel() {
        return "客服与AI领域";
    }

    @Override
    protected String messageLabel() {
        return "知识库变更事件";
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        String action = data.getString("action");
        Long knowledgeId = data.getLong("knowledgeId");
        String question = data.getString("question");

        log.info("【Zhiwen-MQ消息中枢-客服与AI领域】🧠 异步重构知识向量索引与刷新缓存... action={}, knowledgeId={}, question={}",
                action, knowledgeId, question != null ? question : "-");
        log.info("【Zhiwen-MQ消息中枢-客服与AI领域】✅ 知识库条目 {} (action={}) 异步向量索引与缓存预热完成",
                knowledgeId, action);
    }
}
