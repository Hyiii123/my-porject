package com.zhiwen.mq.trade.consumer;

import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.trade.constant.TradeMqConstants;
import com.zhiwen.mq.trade.feign.RemoteTradeInternalService;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 交易领域：订单超时未支付自动关单消费者 (基于 RocketMQ 延时消息，调度远程交易服务)
 */
@Component
@RocketMQMessageListener(
    topic = TradeMqConstants.TRADE_ORDER_TIMEOUT_TOPIC,
    consumerGroup = TradeMqConstants.ORDER_TIMEOUT_CONSUMER_GROUP
)
public class TradeOrderTimeoutConsumer extends AbstractJsonMqConsumer {

    private final RemoteTradeInternalService tradeInternalService;

    public TradeOrderTimeoutConsumer(RemoteTradeInternalService tradeInternalService) {
        this.tradeInternalService = tradeInternalService;
    }

    @Override
    protected String domainLabel() {
        return "交易领域";
    }

    @Override
    protected String messageLabel() {
        return "订单超时延时关单消息";
    }

    @Override
    protected boolean rethrowOnFailure() {
        return true;
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        Long orderId = data.getLong("orderId");
        if (orderId == null) {
            return;
        }
        AjaxResult result = tradeInternalService.cancelOrder(orderId, SecurityConstants.INNER);
        if (result != null && !result.isSuccess()) {
            log.warn("【Zhiwen-MQ消息中枢-交易领域】关单接口返回非成功状态: orderId={}, result={}", orderId, result);
        } else {
            log.info("【Zhiwen-MQ消息中枢-交易领域】订单超时关单执行完毕, orderId={}, 响应结果={}", orderId, result);
        }
    }
}
