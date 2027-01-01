package com.zhiwen.mq.education.consumer;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.mq.common.AbstractJsonMqConsumer;
import com.zhiwen.mq.education.feign.RemoteEducationInternalService;
import java.util.ArrayList;
import java.util.List;

/**
 * 教育领域课程履约消费者基类（强制校验下游 AjaxResult.isSuccess，严禁吞掉 HTTP 200 错误响应）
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
        if (!shouldProceed(orderId, userId)) {
            log.info("【Zhiwen-MQ消息中枢-教育领域】跳过已变更/乱序订单 {} 的{}履约, userId={}",
                    orderId, actionLabel(), userId);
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
            AjaxResult res = fulfillCourse(courseId, userId);
            if (res == null || !res.isSuccess()) {
                throw new IllegalStateException("下游教育服务" + actionLabel() + "失败，触发 MQ 重试: orderId="
                        + orderId + ", userId=" + userId + ", courseId=" + courseId + ", res=" + res);
            }
            log.info("【Zhiwen-MQ消息中枢-教育领域】成功调用教育微服务为用户 {} {}课程 {} (订单 {})",
                    userId, actionLabel(), courseId, orderId);
        }
        log.info("【Zhiwen-MQ消息中枢-教育领域】订单 {} 全部课程{}完毕, 用户: {}, 课程数: {}",
                orderId, actionLabel(), userId, courseIds.size());
    }

    protected boolean shouldProceed(Long orderId, Long userId) {
        return true;
    }

    protected abstract String actionLabel();

    protected abstract AjaxResult fulfillCourse(Long courseId, Long userId);
}
