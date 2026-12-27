package com.zhiwen.mq.trade.consumer;

import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.trade.constant.TradeMqConstants;
import com.zhiwen.mq.trade.feign.RemoteTradeInternalService;
import java.util.Map;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 交易领域：订单即将超时催付提醒消费者 (提前 5 分钟延时预警)
 */
@Component
@RocketMQMessageListener(
    topic = TradeMqConstants.TRADE_ORDER_EXPIRING_REMINDER_TOPIC,
    consumerGroup = TradeMqConstants.ORDER_EXPIRING_REMINDER_CONSUMER_GROUP
)
public class TradeOrderExpiringReminderConsumer extends AbstractJsonMqConsumer {

    private final RemoteTradeInternalService tradeInternalService;

    public TradeOrderExpiringReminderConsumer(RemoteTradeInternalService tradeInternalService) {
        this.tradeInternalService = tradeInternalService;
    }

    @Override
    protected String domainLabel() {
        return "交易领域";
    }

    @Override
    protected String messageLabel() {
        return "订单即将超时催付预警消息";
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        Long orderId = data.getLong("orderId");
        if (orderId == null) {
            return;
        }
        AjaxResult res = tradeInternalService.getOrder(orderId, SecurityConstants.INNER);
        if (res == null || !res.isSuccess() || res.get("data") == null) {
            log.warn("【Zhiwen-MQ消息中枢-交易领域】未能查询到订单信息或已删除, orderId={}", orderId);
            return;
        }
        Map<?, ?> order = (Map<?, ?>) res.get("data");
        Object statusObj = order.get("orderStatus");
        Integer status = statusObj instanceof Number ? ((Number) statusObj).intValue() : null;
        if (status != null && status == 0) {
            log.info("【Zhiwen-MQ消息中枢-交易领域】🔔 订单即将失效预警！订单号: {}, 用户: {}, 请尽快完成支付！",
                    order.get("orderNo"), order.get("userId"));
        } else {
            log.info("【Zhiwen-MQ消息中枢-交易领域】订单已非待支付状态 (status={}), 无需发送催付提醒, orderId={}", status, orderId);
        }
    }
}
