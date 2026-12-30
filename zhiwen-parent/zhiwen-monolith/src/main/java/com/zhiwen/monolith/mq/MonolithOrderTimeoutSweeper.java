package com.zhiwen.monolith.mq;

import com.zhiwen.common.core.context.SecurityContextHolder;
import com.zhiwen.trade.service.ITradeOrderService;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 进程内延时关单持久兜底巡检器。
 *
 * <p>当单体容器发生重启导致内存 ScheduledExecutor 队列重置时，本定时巡检器每 2 分钟扫描
 * zhiwen_trade.tr_order 中已超时的待支付订单并幂等执行关单与优惠券退还。</p>
 */
@Component
public class MonolithOrderTimeoutSweeper {

    private static final Logger log = LoggerFactory.getLogger(MonolithOrderTimeoutSweeper.class);

    private final JdbcTemplate tradeJdbcTemplate;
    private final ITradeOrderService orderService;

    public MonolithOrderTimeoutSweeper(
            @Qualifier("tradeJdbcTemplate") JdbcTemplate tradeJdbcTemplate,
            ITradeOrderService orderService) {
        this.tradeJdbcTemplate = tradeJdbcTemplate;
        this.orderService = orderService;
    }

    @Scheduled(fixedDelay = 120_000L, initialDelay = 60_000L)
    public void sweepExpiredPendingOrders() {
        try {
            List<Long> expiredIds = tradeJdbcTemplate.queryForList(
                    "SELECT id FROM tr_order WHERE del_flag = 0 AND order_status = 0 "
                            + "AND expire_time IS NOT NULL AND expire_time < NOW() LIMIT 50",
                    Long.class);
            if (expiredIds.isEmpty()) {
                return;
            }
            SecurityContextHolder.setUserId("1");
            try {
                for (Long orderId : expiredIds) {
                    try {
                        orderService.cancelOrder(orderId);
                        log.info("[MonolithOrderTimeoutSweeper] 兜底关闭超时未支付订单: orderId={}", orderId);
                    } catch (Exception ex) {
                        log.debug("[MonolithOrderTimeoutSweeper] 跳过订单 {}: {}", orderId, ex.getMessage());
                    }
                }
            } finally {
                SecurityContextHolder.remove();
            }
        } catch (Exception ex) {
            log.warn("[MonolithOrderTimeoutSweeper] 巡检超时订单异常: {}", ex.getMessage());
        }
    }
}
