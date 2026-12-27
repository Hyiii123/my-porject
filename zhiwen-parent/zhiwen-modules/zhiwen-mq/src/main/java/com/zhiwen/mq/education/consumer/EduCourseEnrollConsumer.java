package com.zhiwen.mq.education.consumer;

import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.mq.education.constant.EducationMqConstants;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 教育领域：课程支付履约消费者 (监听支付成功消息，调度教育服务为用户开课)
 */
@Component
@RocketMQMessageListener(
    topic = EducationMqConstants.TRADE_ORDER_PAID_TOPIC,
    consumerGroup = EducationMqConstants.EDU_ENROLL_CONSUMER_GROUP
)
public class EduCourseEnrollConsumer extends AbstractCourseFulfillmentConsumer {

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
    protected void fulfillCourse(Long courseId, Long userId) {
        educationInternalService.enrollCourseForUser(courseId, userId, SecurityConstants.INNER);
    }
}
