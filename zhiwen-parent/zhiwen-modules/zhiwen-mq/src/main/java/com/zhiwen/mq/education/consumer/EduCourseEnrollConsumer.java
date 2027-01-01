package com.zhiwen.mq.education.consumer;

import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.education.constant.EducationMqConstants;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import com.zhiwen.mq.trade.feign.RemoteTradeInternalService;
import java.util.Map;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 教育领域：课程支付履约消费者 (监听支付成功消息，反查订单状态防乱序重开后调度教育服务开课)
 */
@Component
@RocketMQMessageListener(
    topic = EducationMqConstants.TRADE_ORDER_PAID_TOPIC,
    consumerGroup = EducationMqConstants.EDU_ENROLL_CONSUMER_GROUP
)
public class EduCourseEnrollConsumer extends AbstractCourseFulfillmentConsumer {

    @Autowired(required = false)
    private RemoteTradeInternalService tradeInternalService;

    public EduCourseEnrollConsumer(RemoteEducationInternalService educationInternalService) {
        super(educationInternalService);
    }

    @Override
    protected String messageLabel() {
        return "支付成功开课履约消息";
    }

    @Override
    protected String actionLabel() {
        return "开通";
    }

    @Override
    protected boolean shouldProceed(Long orderId, Long userId) {
        if (orderId == null || tradeInternalService == null) {
            return true;
        }
        AjaxResult res = tradeInternalService.getOrder(orderId, SecurityConstants.INNER);
        if (res != null && res.isSuccess() && res.get("data") instanceof Map<?, ?> ord) {
            Object stObj = ord.get("orderStatus");
            Integer st = stObj instanceof Number n ? n.intValue() : null;
            // 仅当订单仍为已支付(1)或退款审核中(2)时允许开通，严防已退款(3)/已取消(4)乱序重开课
            if (st != null && (st == 3 || st == 4 || st == 0)) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected AjaxResult fulfillCourse(Long courseId, Long userId) {
        return educationInternalService.enrollCourseForUser(courseId, userId, SecurityConstants.INNER);
    }
}
