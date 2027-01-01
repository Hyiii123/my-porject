package com.zhiwen.mq.education.consumer;

import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.education.constant.EducationMqConstants;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 教育领域：订单退款逆向履约消费者 (监听退款消息，调度教育服务撤销课程权限与学情)
 */
@Component
@RocketMQMessageListener(
    topic = EducationMqConstants.TRADE_ORDER_REFUNDED_TOPIC,
    consumerGroup = EducationMqConstants.EDU_REFUND_CONSUMER_GROUP
)
public class EduCourseRefundConsumer extends AbstractCourseFulfillmentConsumer {

    public EduCourseRefundConsumer(RemoteEducationInternalService educationInternalService) {
        super(educationInternalService);
    }

    @Override
    protected String messageLabel() {
        return "退款撤课逆向履约消息";
    }

    @Override
    protected String actionLabel() {
        return "撤销";
    }

    @Override
    protected AjaxResult fulfillCourse(Long courseId, Long userId) {
        return educationInternalService.revokeCourseForUser(courseId, userId, SecurityConstants.INNER);
    }
}
