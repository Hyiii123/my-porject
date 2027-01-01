package com.zhiwen.mq.education.consumer;

import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.education.constant.EducationMqConstants;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.springframework.stereotype.Component;

/**
 * 教育领域：学员完课打卡异步广播消费者 (真实调用教育内部接口幂等结算学分奖励)
 */
@Component
@RocketMQMessageListener(
    topic = EducationMqConstants.EDU_COURSE_COMPLETED_TOPIC,
    consumerGroup = EducationMqConstants.EDU_COURSE_COMPLETED_CONSUMER_GROUP
)
public class EduCourseCompletedConsumer extends AbstractJsonMqConsumer {

    private final RemoteEducationInternalService educationInternalService;

    public EduCourseCompletedConsumer(RemoteEducationInternalService educationInternalService) {
        this.educationInternalService = educationInternalService;
    }

    @Override
    protected String domainLabel() {
        return "教育领域";
    }

    @Override
    protected String messageLabel() {
        return "学员完课打卡广播";
    }

    @Override
    protected boolean rethrowOnFailure() {
        return true;
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        Long userId = data.getLong("userId");
        Long courseId = data.getLong("courseId");
        int rewardPoints = data.getInteger("rewardPoints") != null ? data.getInteger("rewardPoints") : 50;
        String badge = data.getString("badge");
        if (userId == null || courseId == null) {
            log.warn("【Zhiwen-MQ消息中枢-教育领域】完课消息参数不全, message={}", rawMessage);
            return;
        }
        AjaxResult res = educationInternalService.grantCourseCompleteReward(
                courseId, userId, rewardPoints, SecurityConstants.INNER);
        if (res == null || !res.isSuccess()) {
            throw new IllegalStateException("完课学分结算失败，触发 MQ 重试: userId=" + userId + ", courseId=" + courseId);
        }
        log.info("【Zhiwen-MQ消息中枢-教育领域】完课奖励已结算 userId={}, courseId={}, points={}, badge={}, res={}",
                userId, courseId, rewardPoints, badge != null ? badge : "COURSE_MASTER", res.get("msg"));
    }
}
