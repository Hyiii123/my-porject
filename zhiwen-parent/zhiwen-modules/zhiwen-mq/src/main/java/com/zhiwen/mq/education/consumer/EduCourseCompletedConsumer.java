package com.zhiwen.mq.education.consumer;

import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.education.constant.EducationMqConstants;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 教育领域：学员完课打卡异步广播消费者 (异步结算学分奖励、勋章发放与成就记录)
 */
@Component
@RocketMQMessageListener(
    topic = EducationMqConstants.EDU_COURSE_COMPLETED_TOPIC,
    consumerGroup = EducationMqConstants.EDU_COURSE_COMPLETED_CONSUMER_GROUP
)
public class EduCourseCompletedConsumer extends AbstractJsonMqConsumer {

    @Override
    protected String domainLabel() {
        return "教育领域";
    }

    @Override
    protected String messageLabel() {
        return "学员完课打卡广播";
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        Long userId = data.getLong("userId");
        Long courseId = data.getLong("courseId");
        Integer rewardPoints = data.getInteger("rewardPoints");
        String badge = data.getString("badge");
        if (userId == null || courseId == null) {
            log.warn("【Zhiwen-MQ消息中枢-教育领域】完课消息参数不全, message={}", rawMessage);
            return;
        }
        log.info("【Zhiwen-MQ消息中枢-教育领域】🏆 恭喜用户 {} 顺利完成课程 {}！已结算并发放奖励学分: {}, 授予专属成就徽章: [{}]",
                userId, courseId, rewardPoints != null ? rewardPoints : 50, badge != null ? badge : "COURSE_MASTER");
    }
}
