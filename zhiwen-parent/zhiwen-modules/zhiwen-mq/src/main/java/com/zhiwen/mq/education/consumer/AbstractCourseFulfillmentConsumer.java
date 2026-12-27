package com.zhiwen.mq.education.consumer;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import java.util.ArrayList;
import java.util.List;

/**
 * 教育领域课程履约消费者基类（统一支付开课与退款撤课的参数解析与逐课执行模板）
 */
public abstract class AbstractCourseFulfillmentConsumer extends AbstractJsonMqConsumer {

    protected final RemoteEducationInternalService educationInternalService;

    protected AbstractCourseFulfillmentConsumer(RemoteEducationInternalService educationInternalService) {
        this.educationInternalService = educationInternalService;
    }

    @Override
    protected String domainLabel() {
        return "教育领域";
    }

    @Override
    protected boolean rethrowOnFailure() {
        return true;
    }

    @Override
    protected void handle(JSONObject data, String rawMessage) {
        Long userId = data.getLong("userId");
        Long orderId = data.getLong("orderId");
        JSONArray courses = data.getJSONArray("courseIds");
        if (userId == null || courses == null || courses.isEmpty()) {
            log.warn("【Zhiwen-MQ消息中枢-教育领域】{}参数不全, message={}", messageLabel(), rawMessage);
            return;
        }

        List<Long> courseIds = new ArrayList<>(courses.size());
        for (int i = 0; i < courses.size(); i++) {
            Long cid = courses.getLong(i);
            if (cid != null) {
                courseIds.add(cid);
            }
        }

        for (Long courseId : courseIds) {
            fulfillCourse(courseId, userId);
            log.info("【Zhiwen-MQ消息中枢-教育领域】成功调用教育微服务为用户 {} {}课程 {} (订单 {})",
                    userId, actionLabel(), courseId, orderId);
        }
        log.info("【Zhiwen-MQ消息中枢-教育领域】订单 {} 全部课程{}完毕, 用户: {}, 课程数: {}",
                orderId, actionLabel(), userId, courseIds.size());
    }

    protected abstract String actionLabel();

    protected abstract void fulfillCourse(Long courseId, Long userId);
}
