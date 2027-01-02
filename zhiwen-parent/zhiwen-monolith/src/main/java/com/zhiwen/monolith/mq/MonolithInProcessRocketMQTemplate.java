package com.zhiwen.monolith.mq;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.context.SecurityContextHolder;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.trade.domain.TrOrder;
import com.zhiwen.trade.service.ITradeOrderService;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.rocketmq.client.producer.SendCallback;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.Message;
import org.springframework.stereotype.Component;

/**
 * 2C2G 单体进程内轻量消息调度器（完整替代 RocketMQ NameSrv + Broker + Zhiwen-MQ 三容器，节省 ~1.1GB 内存）。
 *
 * <p>保留原有全部 6 大 Topic 业务闭环（支付开课、退款撤课、15分钟延时关单、提前5分钟催付预警、
 * 完课打卡广播、知识库变更日志），并配合 {@link MonolithOrderTimeoutSweeper} 兜底防止容器重启漏关单。</p>
 */
@Primary
@Component("rocketMQTemplate")
public class MonolithInProcessRocketMQTemplate extends RocketMQTemplate {

    private static final Logger log = LoggerFactory.getLogger(MonolithInProcessRocketMQTemplate.class);

    private static final String TOPIC_ORDER_TIMEOUT = "TRADE_ORDER_TIMEOUT_TOPIC";
    private static final String TOPIC_ORDER_REMINDER = "TRADE_ORDER_EXPIRING_REMINDER_TOPIC";
    private static final String TOPIC_ORDER_PAID = "TRADE_ORDER_PAID_TOPIC";
    private static final String TOPIC_ORDER_REFUNDED = "TRADE_ORDER_REFUNDED_TOPIC";
    private static final String TOPIC_COURSE_COMPLETED = "EDU_COURSE_COMPLETED_TOPIC";
    private static final String TOPIC_KNOWLEDGE_SYNC = "CUSTOMER_KNOWLEDGE_SYNC_TOPIC";

    /**
     * 对齐微服务 RocketMQ broker.conf 自定义延时级别表（level 1..19，单位秒）：
     * level 1=1s, 2=5s, 14=10m(600s), 15=15m(900s), 16=20m(1200s), 17=30m(1800s), 18=1h, 19=2h。
     */
    private static final long[] DELAY_LEVEL_SECONDS = {
            0L, 1L, 5L, 10L, 30L, 60L, 120L, 180L, 240L, 300L, 360L, 420L, 480L, 540L, 600L, 900L, 1200L, 1800L, 3600L, 7200L
    };

    private final IEduLearningService learningService;
    private final ITradeOrderService orderService;
    private final ScheduledExecutorService scheduler;

    public MonolithInProcessRocketMQTemplate(
            @Lazy IEduLearningService learningService,
            @Lazy ITradeOrderService orderService) {
        this.learningService = learningService;
        this.orderService = orderService;
        this.scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "monolith-inproc-mq");
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public void afterPropertiesSet() {
        // 禁止初始化真实 RocketMQ DefaultMQProducer 网络连接
        log.info("[Monolith-MQ] 进程内轻量事件调度器已就绪（零 RocketMQ 容器开销）");
    }

    @Override
    public void destroy() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(15, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException ie) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public SendResult syncSend(String destination, Message<?> message, long timeout, int delayLevel) {
        String payload = extractPayload(message);
        long delaySec = resolveDelaySeconds(delayLevel);
        scheduleDispatch(destination, payload, delaySec);
        return okResult();
    }

    @Override
    public SendResult syncSend(String destination, Message<?> message, long timeout) {
        return syncSend(destination, message, timeout, 0);
    }

    @Override
    public SendResult syncSend(String destination, Object payload) {
        scheduleDispatch(destination, payload == null ? "" : String.valueOf(payload), 0L);
        return okResult();
    }

    @Override
    public void asyncSend(String destination, Message<?> message, SendCallback sendCallback) {
        String payload = extractPayload(message);
        scheduleDispatch(destination, payload, 0L);
        if (sendCallback != null) {
            try {
                sendCallback.onSuccess(okResult());
            } catch (Exception ignored) {
            }
        }
    }

    private void scheduleDispatch(String destination, String payload, long delaySec) {
        String topic = normalizeTopic(destination);
        Runnable task = () -> dispatch(topic, payload);
        if (delaySec > 0) {
            scheduler.schedule(task, delaySec, TimeUnit.SECONDS);
        } else {
            scheduler.execute(task);
        }
    }

    private void dispatch(String topic, String rawPayload) {
        JSONObject data;
        try {
            data = JSON.parseObject(rawPayload);
        } catch (Exception ex) {
            log.debug("[Monolith-MQ] 非 JSON 消息跳过 topic={}: {}", topic, ex.getMessage());
            return;
        }
        if (data == null) {
            return;
        }
        try {
            switch (topic) {
                case TOPIC_ORDER_PAID -> handleCourseFulfillment(data, true);
                case TOPIC_ORDER_REFUNDED -> handleCourseFulfillment(data, false);
                case TOPIC_ORDER_TIMEOUT -> handleOrderTimeout(data);
                case TOPIC_ORDER_REMINDER -> handleOrderReminder(data);
                case TOPIC_COURSE_COMPLETED -> log.info(
                        "[Monolith-MQ] 完课打卡结算: userId={}, courseId={}, rewardPoints={}",
                        data.getLong("userId"), data.getLong("courseId"), data.getInteger("rewardPoints"));
                case TOPIC_KNOWLEDGE_SYNC -> log.info(
                        "[Monolith-MQ] 知识库变更同步: action={}, knowledgeId={}",
                        data.getString("action"), data.getLong("knowledgeId"));
                default -> log.debug("[Monolith-MQ] 收到事件 topic={}", topic);
            }
        } catch (Exception ex) {
            log.error("[Monolith-MQ] 处理事件异常 topic={}, payload={}", topic, rawPayload, ex);
        }
    }

    private void handleCourseFulfillment(JSONObject data, boolean enroll) {
        Long userId = data.getLong("userId");
        Long orderId = data.getLong("orderId");
        JSONArray courses = data.getJSONArray("courseIds");
        if (userId == null || courses == null || courses.isEmpty()) {
            return;
        }
        // 反查订单真实状态，防止支付/退款乱序消息重开已退款/已取消课程
        if (orderId != null) {
            try {
                TrOrder order = orderService.findOrder(orderId);
                if (order != null && order.getOrderStatus() != null) {
                    if (enroll && (order.getOrderStatus() == 3 || order.getOrderStatus() == 4)) {
                        log.info("[Monolith-MQ] 订单已退款/关闭，跳过开课履约: orderId={}, status={}", orderId, order.getOrderStatus());
                        return;
                    }
                    if (!enroll && order.getOrderStatus() == 1 && Integer.valueOf(1).equals(order.getPaymentStatus())) {
                        log.info("[Monolith-MQ] 订单仍为已支付状态，跳过撤课: orderId={}", orderId);
                        return;
                    }
                }
            } catch (Exception ex) {
                log.warn("[Monolith-MQ] 反查订单状态异常 orderId={}: {}", orderId, ex.getMessage());
            }
        }
        for (int i = 0; i < courses.size(); i++) {
            Long courseId = courses.getLong(i);
            if (courseId == null) {
                continue;
            }
            RuntimeException last = null;
            for (int attempt = 1; attempt <= 3; attempt++) {
                try {
                    if (enroll) {
                        learningService.enrollCourseForUser(userId, courseId);
                    } else {
                        learningService.revokeCourseForUser(userId, courseId);
                    }
                    last = null;
                    break;
                } catch (RuntimeException ex) {
                    last = ex;
                    if (attempt < 3) {
                        try { Thread.sleep(200L * attempt); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); break; }
                    }
                }
            }
            if (last != null) {
                log.error("[Monolith-MQ] 课程{}重试 3 次后仍失败: userId={}, courseId={}",
                        enroll ? "开通" : "撤销", userId, courseId, last);
                throw last;
            }
        }
        log.info("[Monolith-MQ] 课程{}履约完成: userId={}, orderId={}, count={}",
                enroll ? "开通" : "撤销", userId, data.getLong("orderId"), courses.size());
    }

    private void handleOrderTimeout(JSONObject data) {
        Long orderId = data.getLong("orderId");
        if (orderId == null) {
            return;
        }
        TrOrder order;
        try {
            order = orderService.findOrder(orderId);
        } catch (Exception ex) {
            return;
        }
        if (order == null || order.getOrderStatus() == null || order.getOrderStatus() != 0) {
            return;
        }
        orderService.cancelOrderInternal(orderId);
        log.info("[Monolith-MQ] 订单超时自动关单成功: orderId={}", orderId);
    }

    private void handleOrderReminder(JSONObject data) {
        Long orderId = data.getLong("orderId");
        if (orderId == null) {
            return;
        }
        try {
            TrOrder order = orderService.findOrder(orderId);
            if (order != null && Integer.valueOf(0).equals(order.getOrderStatus())) {
                log.info("[Monolith-MQ] 订单即将失效催付预警: orderNo={}, userId={}", order.getOrderNo(), order.getUserId());
            }
        } catch (Exception ignored) {
        }
    }

    private static String extractPayload(Message<?> message) {
        if (message == null || message.getPayload() == null) {
            return "";
        }
        Object payload = message.getPayload();
        return payload instanceof String s ? s : JSON.toJSONString(payload);
    }

    private static String normalizeTopic(String destination) {
        if (destination == null) {
            return "";
        }
        int colon = destination.indexOf(':');
        return colon > 0 ? destination.substring(0, colon) : destination;
    }

    private static long resolveDelaySeconds(int delayLevel) {
        if (delayLevel <= 0) {
            return 0L;
        }
        if (delayLevel >= DELAY_LEVEL_SECONDS.length) {
            return DELAY_LEVEL_SECONDS[DELAY_LEVEL_SECONDS.length - 1];
        }
        return DELAY_LEVEL_SECONDS[delayLevel];
    }

    private static SendResult okResult() {
        SendResult res = new SendResult();
        res.setSendStatus(SendStatus.SEND_OK);
        res.setMsgId("monolith-" + UUID.randomUUID().toString().replace("-", ""));
        return res;
    }
}
