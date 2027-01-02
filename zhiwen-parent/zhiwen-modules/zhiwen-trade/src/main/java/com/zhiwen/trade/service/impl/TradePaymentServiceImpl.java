package com.zhiwen.trade.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.trade.domain.*;
import com.zhiwen.trade.mapper.*;
import com.zhiwen.trade.service.ITradeCouponService;
import com.zhiwen.trade.service.ITradeOrderService;
import com.zhiwen.trade.service.ITradePaymentService;
import com.zhiwen.trade.service.support.TradeUtils;
import com.alibaba.fastjson2.JSON;
import com.zhiwen.trade.mq.RocketMQTopicConstants;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.TimeUnit;

import static com.zhiwen.trade.service.support.TradeUtils.*;

/**
 * 支付与退款领域服务实现类
 */
@Service
@Primary
public class TradePaymentServiceImpl implements ITradePaymentService {

    private static final Logger log = LoggerFactory.getLogger(TradePaymentServiceImpl.class);

    @org.springframework.beans.factory.annotation.Value("${zhiwen.trade.demo-mode:${ZW_TRADE_DEMO_ENABLED:false}}")
    private boolean tradeDemoMode;

    private final TrOrderMapper orderMapper;
    private final TrOrderItemMapper itemMapper;
    private final TrPaymentOrderMapper paymentMapper;
    private final TrRefundApplyMapper refundMapper;
    private final MktCouponMapper couponMapper;
    private final ITradeOrderService orderService;
    private final ITradeCouponService couponService;
    private final Environment environment;
    private final com.zhiwen.trade.service.support.payment.PaymentStrategyFactory paymentStrategyFactory;

    @Autowired(required = false)
    private RocketMQTemplate rocketMQTemplate;

    @Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    public TradePaymentServiceImpl(TrOrderMapper orderMapper,
                                   TrOrderItemMapper itemMapper,
                                   TrPaymentOrderMapper paymentMapper,
                                   TrRefundApplyMapper refundMapper,
                                   MktCouponMapper couponMapper,
                                   @Qualifier("tradeOrderServiceImpl") ITradeOrderService orderService,
                                   @Qualifier("tradeCouponServiceImpl") ITradeCouponService couponService,
                                   Environment environment,
                                   com.zhiwen.trade.service.support.payment.PaymentStrategyFactory paymentStrategyFactory) {
        this.orderMapper = orderMapper;
        this.itemMapper = itemMapper;
        this.paymentMapper = paymentMapper;
        this.refundMapper = refundMapper;
        this.couponMapper = couponMapper;
        this.orderService = orderService;
        this.couponService = couponService;
        this.environment = environment;
        this.paymentStrategyFactory = paymentStrategyFactory;
    }

    @Override
    public List<Map<String, Object>> paymentChannels() {
        return paymentStrategyFactory.getAvailableChannels();
    }

    @Override
    @Transactional
    public Map<String, Object> createPayment(Map<String, ?> body) {
        Long orderId = longValue(body == null ? null : body.get("orderId"));
        TrOrder order = orderService.findOrder(orderId);
        require(Objects.equals(order.getUserId(), currentUserId()), "无权支付该订单");
        require(order.getOrderStatus() == 0, "订单当前状态不可发起支付"
                + (order.getOrderStatus() == 4 ? "（订单已超时关闭）" : order.getOrderStatus() == 1 ? "（订单已支付）" : ""));

        String channel = defaultText(body == null ? null : body.get("channel"),
                defaultText(body == null ? null : body.get("paymentChannel"), "wechat"));

        TrPaymentOrder payment = paymentMapper.selectOne(new LambdaQueryWrapper<TrPaymentOrder>()
                .eq(TrPaymentOrder::getOrderId, order.getId())
                .eq(TrPaymentOrder::getPaymentChannel, channel));
        if (payment == null) {
            payment = new TrPaymentOrder();
            payment.setId(newId());
            payment.setPaymentNo("PAY" + com.baomidou.mybatisplus.core.toolkit.IdWorker.getIdStr());
            payment.setOrderId(order.getId());
            payment.setPaymentChannel(channel);
            payment.setAmount(order.getPayableAmount());
            payment.setStatus(0);
            payment.setExpireTime(order.getExpireTime());
            payment.setCreateTime(LocalDateTime.now());
            payment.setUpdateTime(LocalDateTime.now());
            payment.setVersion(0);
            paymentMapper.insert(payment);
        }

        order.setPaymentChannel(channel);
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);

        return paymentStrategyFactory.buildPayment(order, payment, channel);
    }

    @Autowired(required = false)
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    private void invalidateTradeCaches(Long userId) {
        if (redisService == null) return;
        try {
            if (userId != null) {
                java.util.Collection<String> uKeys = redisService.scanKeys("trade:order:paged:" + userId + ":*", 100);
                if (uKeys != null && !uKeys.isEmpty()) redisService.deleteObject(uKeys);
            }
            java.util.Collection<String> aKeys = redisService.scanKeys("trade:order:paged:admin:*", 100);
            if (aKeys != null && !aKeys.isEmpty()) redisService.deleteObject(aKeys);
            java.util.Collection<String> rKeys = redisService.scanKeys("trade:refund:legacy:page:*", 100);
            if (rKeys != null && !rKeys.isEmpty()) redisService.deleteObject(rKeys);
            java.util.Collection<String> sKeys = redisService.scanKeys("trade:stats:*", 50);
            if (sKeys != null && !sKeys.isEmpty()) redisService.deleteObject(sKeys);
        } catch (Exception ignored) {}
    }

    private void closeExpiredOrderRequiresNew(Long orderId, LocalDateTime now) {
        if (transactionManager != null) {
            org.springframework.transaction.support.TransactionTemplate tx =
                    new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            tx.executeWithoutResult(status -> {
                int closed = orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                        .set(TrOrder::getOrderStatus, 4)
                        .set(TrOrder::getUpdateTime, now)
                        .setSql("version = version + 1")
                        .eq(TrOrder::getId, orderId)
                        .eq(TrOrder::getOrderStatus, 0));
                if (closed == 1) {
                    couponService.restoreUserCoupon(orderId);
                }
            });
        } else {
            int closed = orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                    .set(TrOrder::getOrderStatus, 4)
                    .set(TrOrder::getUpdateTime, now)
                    .setSql("version = version + 1")
                    .eq(TrOrder::getId, orderId)
                    .eq(TrOrder::getOrderStatus, 0));
            if (closed == 1) couponService.restoreUserCoupon(orderId);
        }
        invalidateTradeCaches(null);
    }

    @Override
    @Transactional
    public Map<String, Object> simulatePayment(Long orderId) {
        Long currentUid = requireCurrentUserId();
        if (!tradeDemoMode && !SecurityUtils.isAdmin(currentUid)) {
            throw new ServiceException("当前环境已禁用模拟支付通道，请使用正式渠道完成支付");
        }
        TrOrder order = orderService.findOrder(orderId);
        require(Objects.equals(order.getUserId(), currentUid) || SecurityUtils.isAdmin(currentUid), "无权支付该订单");
        require(order.getOrderStatus() == 0, "订单当前状态不可支付"
                + (order.getOrderStatus() == 4 ? "（订单已超时关闭）" : order.getOrderStatus() == 1 ? "（订单已支付）" : ""));

        LocalDateTime now = LocalDateTime.now();
        if (order.getExpireTime() != null && now.isAfter(order.getExpireTime())) {
            closeExpiredOrderRequiresNew(order.getId(), now);
            throw new ServiceException("该订单已超过15分钟支付有效期，已自动超时关闭");
        }
        TrPaymentOrder payment = paymentMapper.selectOne(new LambdaQueryWrapper<TrPaymentOrder>()
                .eq(TrPaymentOrder::getOrderId, orderId).orderByDesc(TrPaymentOrder::getCreateTime).last("limit 1"));
        if (payment == null) {
            payment = new TrPaymentOrder();
            payment.setId(newId());
            payment.setPaymentNo("PAY" + com.baomidou.mybatisplus.core.toolkit.IdWorker.getIdStr());
            payment.setOrderId(orderId);
            payment.setPaymentChannel(defaultText(order.getPaymentChannel(), "wechat"));
            payment.setAmount(order.getPayableAmount());
            payment.setExpireTime(order.getExpireTime());
            payment.setCreateTime(now);
            payment.setVersion(0);
        }
        payment.setStatus(1);
        payment.setThirdPartyNo("DEMO-" + payment.getPaymentNo());
        payment.setPaidTime(now);
        payment.setUpdateTime(now);
        if (paymentMapper.selectById(payment.getId()) == null) paymentMapper.insert(payment);
        else paymentMapper.updateById(payment);

        boolean updated = orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                .set(TrOrder::getPaymentStatus, 1)
                .set(TrOrder::getOrderStatus, 1)
                .set(TrOrder::getPaidAmount, order.getPayableAmount())
                .set(TrOrder::getPaidTime, now)
                .set(TrOrder::getPaymentChannel, payment.getPaymentChannel())
                .set(TrOrder::getUpdateTime, now)
                .setSql("version = version + 1")
                .eq(TrOrder::getId, order.getId())
                .eq(TrOrder::getOrderStatus, 0)) > 0;
        if (!updated) {
            throw new ServiceException("订单已被处理或支付状态已变更，请勿重复支付");
        }
        order.setPaymentStatus(1);
        order.setOrderStatus(1);
        order.setPaidAmount(order.getPayableAmount());
        order.setPaidTime(now);
        order.setPaymentChannel(payment.getPaymentChannel());
        order.setUpdateTime(now);

        final TrOrder paidOrder = order;
        runAfterCommit(() -> {
            invalidateTradeCaches(paidOrder.getUserId());
            sendOrderPaidMessage(paidOrder);
            orderService.enrollPurchasedCourses(paidOrder);
        });
        return orderService.orderView(order);
    }

    private void sendOrderPaidMessage(TrOrder order) {
        String paidTime = order != null && order.getPaidTime() != null
                ? order.getPaidTime().toString() : LocalDateTime.now().toString();
        sendOrderEvent(RocketMQTopicConstants.TRADE_ORDER_PAID_TOPIC, "支付履约", order, Map.of("paidTime", paidTime));
    }

    private void sendOrderRefundedMessage(TrOrder order, BigDecimal refundAmount) {
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("refundAmount", refundAmount != null ? refundAmount.toString() : "0");
        extra.put("refundTime", order != null && order.getRefundTime() != null
                ? order.getRefundTime().toString() : LocalDateTime.now().toString());
        sendOrderEvent(RocketMQTopicConstants.TRADE_ORDER_REFUNDED_TOPIC, "退款逆向履约", order, extra);
    }

    private void sendOrderEvent(String topic, String eventLabel, TrOrder order, Map<String, Object> extraFields) {
        if (rocketMQTemplate == null || order == null) {
            log.warn("RocketMQTemplate not available, skipping {} message for order {}",
                    eventLabel, order != null ? order.getId() : null);
            return;
        }
        try {
            List<Long> courseIds = itemMapper.selectList(new LambdaQueryWrapper<TrOrderItem>()
                    .eq(TrOrderItem::getOrderId, order.getId()))
                    .stream().map(TrOrderItem::getCourseId).filter(Objects::nonNull).distinct().toList();

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("orderId", order.getId());
            payload.put("userId", order.getUserId());
            payload.put("courseIds", courseIds);
            if (extraFields != null) {
                payload.putAll(extraFields);
            }
            rocketMQTemplate.syncSend(
                    topic,
                    MessageBuilder.withPayload(JSON.toJSONString(payload)).build(),
                    3000
            );
            log.info("【RocketMQ】成功发送{}消息, orderId={}, userId={}, courseIds={}",
                    eventLabel, order.getId(), order.getUserId(), courseIds);
        } catch (Exception e) {
            log.error("【RocketMQ】发送{}消息失败, orderId={}", eventLabel, order.getId(), e);
        }
    }

    @Override
    public Map<String, Object> paymentState(Long orderId) {
        TrOrder order = orderService.findOrder(orderId);
        require(Objects.equals(order.getUserId(), currentUserId()) || SecurityUtils.isAdmin(currentUserId()), "无权查看该订单");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("orderId", order.getId());
        result.put("status", order.getPaymentStatus());
        result.put("paymentStatus", order.getPaymentStatus());
        result.put("expireTime", order.getExpireTime());
        result.put("paidTime", order.getPaidTime());
        return result;
    }

    @Override
    @Transactional
    public Map<String, Object> applyRefund(Map<String, ?> body) {
        Long detailId = longValue(body == null ? null : body.get("orderDetailId"));
        TrOrderItem item = detailId == null ? null : itemMapper.selectById(detailId);
        require(item != null, "订单明细不存在");
        TrOrder order = orderService.findOrder(item.getOrderId());
        Long currentUid = requireCurrentUserId();
        require(Objects.equals(order.getUserId(), currentUid), "无权申请退款");
        require(Integer.valueOf(1).equals(order.getPaymentStatus()) && Integer.valueOf(1).equals(order.getOrderStatus()), "当前订单不可申请退款");

        int lockedOrder = orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                .set(TrOrder::getOrderStatus, 2)
                .set(TrOrder::getUpdateTime, LocalDateTime.now())
                .setSql("version = version + 1")
                .eq(TrOrder::getId, order.getId())
                .eq(TrOrder::getOrderStatus, 1));
        if (lockedOrder != 1) {
            TrRefundApply existingPending = refundMapper.selectOne(new LambdaQueryWrapper<TrRefundApply>()
                    .eq(TrRefundApply::getOrderId, order.getId())
                    .eq(TrRefundApply::getStatus, 0)
                    .orderByDesc(TrRefundApply::getCreateTime).last("limit 1"));
            if (existingPending != null) return refundView(existingPending);
            throw new ServiceException("该订单退款申请正在处理中或状态已变更");
        }

        BigDecimal paidCap = order.getPaidAmount() != null ? order.getPaidAmount() : BigDecimal.ZERO;
        BigDecimal itemPayable = item.getPayableAmount() != null ? item.getPayableAmount() : BigDecimal.ZERO;
        BigDecimal safeRefundAmount = itemPayable.min(paidCap).max(BigDecimal.ZERO);

        TrRefundApply value = new TrRefundApply();
        value.setId(newId());
        value.setRefundNo("REF" + com.baomidou.mybatisplus.core.toolkit.IdWorker.getIdStr());
        value.setOrderId(order.getId());
        value.setUserId(currentUid);
        value.setRefundAmount(safeRefundAmount);
        value.setReason(defaultText(body == null ? null : body.get("refundReason"),
                defaultText(body == null ? null : body.get("questionDesc"), "用户申请退款")));
        value.setStatus(0);
        value.setCreateTime(LocalDateTime.now());
        value.setUpdateTime(LocalDateTime.now());
        value.setVersion(0);
        value.setDelFlag(0);
        refundMapper.insert(value);

        runAfterCommit(() -> invalidateTradeCaches(currentUid));
        return refundView(value);
    }

    @Override
    public Map<String, Object> refund(Long id) {
        TrRefundApply value = refundMapper.selectById(id);
        if (value == null) {
            TrOrderItem item = itemMapper.selectById(id);
            if (item != null) {
                value = refundMapper.selectOne(new LambdaQueryWrapper<TrRefundApply>()
                        .eq(TrRefundApply::getOrderId, item.getOrderId())
                        .orderByDesc(TrRefundApply::getCreateTime).orderByDesc(TrRefundApply::getId).last("limit 1"));
            }
        }
        if (value == null) throw new ServiceException("退款记录不存在");
        TrOrder order = orderService.findOrder(value.getOrderId());
        require(Objects.equals(order.getUserId(), currentUserId()) || SecurityUtils.isAdmin(currentUserId()), "无权查看该退款记录");
        return refundView(value);
    }

    @Override
    public IPage<TrRefundApply> pageRefunds(Integer status, long pageNo, long pageSize) {
        Page<TrRefundApply> page = new Page<>(safePage(pageNo), safeSize(pageSize));
        refundMapper.selectPage(page, new LambdaQueryWrapper<TrRefundApply>()
                .eq(status != null, TrRefundApply::getStatus, status)
                .orderByDesc(TrRefundApply::getCreateTime).orderByDesc(TrRefundApply::getId));
        return page;
    }

    @Override
    public Map<String, Object> pageLegacyRefunds(Map<String, ?> params) {
        long pageNo = number(params, "pageNo", number(params, "pageNum", 1));
        long pageSize = number(params, "pageSize", 10);
        Integer status = legacyRefundStatus(params == null ? null : params.get("status"));
        String keyword = defaultText(params == null ? null : params.get("keyword"), null);
        String cacheKey = null;
        if (!StringUtils.hasText(keyword) && redisService != null) {
            cacheKey = "trade:refund:legacy:page:" + status + ":" + pageNo + ":" + pageSize;
            try {
                Map<String, Object> cached = redisService.getCacheObject(cacheKey);
                if (cached != null && !cached.isEmpty()) {
                    return cached;
                }
            } catch (Exception ignored) {}
        }
        IPage<TrRefundApply> page = pageRefunds(status, pageNo, pageSize);
        List<Map<String, Object>> rows = page.getRecords().stream().map(this::legacyRefundView)
                .filter(row -> !StringUtils.hasText(keyword)
                        || String.valueOf(row.getOrDefault("orderNo", "")).contains(keyword)
                        || String.valueOf(row.getOrDefault("userName", "")).contains(keyword))
                .toList();
        Map<String, Object> resultPage = pageView(rows.size() == page.getRecords().size() ? page.getTotal() : rows.size(), rows);
        if (cacheKey != null && redisService != null && !rows.isEmpty()) {
            try {
                redisService.setCacheObject(cacheKey, resultPage, 60L, TimeUnit.SECONDS);
            } catch (Exception ignored) {}
        }
        return resultPage;
    }

    @Override
    @Transactional
    public Map<String, Object> approveRefund(Map<String, ?> body) {
        Long id = longValue(body == null ? null : body.get("id"));
        if (id == null) id = longValue(body == null ? null : body.get("refundId"));
        TrRefundApply value = refundMapper.selectById(id);
        require(value != null, "退款记录不存在");
        require(Integer.valueOf(0).equals(value.getStatus()), "该退款申请已审批，请勿重复操作");

        Object decision = body == null ? null : body.get("status");
        if (decision == null && body != null) decision = body.get("approval");
        String decisionStr = decision == null ? "" : String.valueOf(decision).trim().toLowerCase();
        boolean approved;
        if ("approve".equals(decisionStr) || "approved".equals(decisionStr) || "1".equals(decisionStr) || "pass".equals(decisionStr)) {
            approved = true;
        } else if ("reject".equals(decisionStr) || "rejected".equals(decisionStr) || "2".equals(decisionStr)) {
            approved = false;
        } else {
            throw new ServiceException("非法的审批决定参数，请明确传入 approve 或 reject");
        }

        LocalDateTime now = LocalDateTime.now();
        String remark = defaultText(body == null ? null : body.get("reason"),
                defaultText(body == null ? null : body.get("approvalOpinion"), value.getAuditRemark()));
        int targetStatus = approved ? 1 : 2;
        int casRefund = refundMapper.update(null, new LambdaUpdateWrapper<TrRefundApply>()
                .set(TrRefundApply::getStatus, targetStatus)
                .set(TrRefundApply::getAuditUserId, requireCurrentUserId())
                .set(TrRefundApply::getAuditRemark, remark)
                .set(TrRefundApply::getAuditTime, now)
                .set(approved, TrRefundApply::getRefundedTime, now)
                .set(TrRefundApply::getUpdateTime, now)
                .setSql("version = version + 1")
                .eq(TrRefundApply::getId, value.getId())
                .eq(TrRefundApply::getStatus, 0));
        if (casRefund != 1) {
            throw new ServiceException("退款申请已被其他管理员处理，请刷新重试");
        }
        value.setStatus(targetStatus);
        value.setAuditRemark(remark);
        value.setAuditTime(now);

        TrOrder order = orderMapper.selectById(value.getOrderId());
        if (approved && order != null) {
            orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                    .set(TrOrder::getOrderStatus, 3)
                    .set(TrOrder::getPaymentStatus, 3)
                    .set(TrOrder::getRefundTime, now)
                    .set(TrOrder::getRefundReason, value.getReason())
                    .set(TrOrder::getUpdateTime, now)
                    .setSql("version = version + 1")
                    .eq(TrOrder::getId, order.getId()));
            // 严格按 used_order_id 归还真实用户券
            couponService.restoreUserCoupon(order.getId());
            order.setOrderStatus(3);
            order.setPaymentStatus(3);
            order.setRefundTime(now);

            final TrOrder refundedOrder = order;
            final BigDecimal amt = value.getRefundAmount();
            runAfterCommit(() -> {
                invalidateTradeCaches(refundedOrder.getUserId());
                sendOrderRefundedMessage(refundedOrder, amt);
                orderService.revokePurchasedCourses(refundedOrder);
            });
        } else if (!approved && order != null && Integer.valueOf(2).equals(order.getOrderStatus())) {
            orderMapper.update(null, new LambdaUpdateWrapper<TrOrder>()
                    .set(TrOrder::getOrderStatus, 1)
                    .set(TrOrder::getUpdateTime, now)
                    .setSql("version = version + 1")
                    .eq(TrOrder::getId, order.getId())
                    .eq(TrOrder::getOrderStatus, 2));
            final Long ownerId = order.getUserId();
            runAfterCommit(() -> invalidateTradeCaches(ownerId));
        }
        return legacyRefundView(value);
    }

    @Override
    public Map<String, Object> nextRefund() {
        TrRefundApply value = refundMapper.selectOne(new LambdaQueryWrapper<TrRefundApply>()
                .eq(TrRefundApply::getStatus, 0).orderByAsc(TrRefundApply::getCreateTime).last("limit 1"));
        if (value == null) return Map.of();
        return legacyRefundView(value);
    }

    @Override
    public Map<String, Object> legacyRefundViewForApi(Long id) {
        TrRefundApply value = refundMapper.selectById(id);
        if (value == null) throw new ServiceException("退款记录不存在");
        return legacyRefundView(value);
    }

    @Override
    public Map<String, Object> statistics() {
        String cacheKey = "trade:stats:overview";
        if (redisService != null) {
            Map<String, Object> cached = redisService.getCacheObject(cacheKey);
            if (cached != null && !cached.isEmpty()) {
                return cached;
            }
        }
        Map<String, Object> stats = orderMapper.selectOrderStats();
        if (stats == null) stats = Map.of();
        BigDecimal totalRefundAmount = refundMapper.selectTotalRefundAmount();
        if (totalRefundAmount == null) totalRefundAmount = BigDecimal.ZERO;

        BigDecimal totalAmount = stats.get("totalAmount") != null ? new BigDecimal(stats.get("totalAmount").toString()) : BigDecimal.ZERO;
        BigDecimal pendingAmount = stats.get("pendingAmount") != null ? new BigDecimal(stats.get("pendingAmount").toString()) : BigDecimal.ZERO;
        BigDecimal paidAmount = stats.get("paidAmount") != null ? new BigDecimal(stats.get("paidAmount").toString()) : BigDecimal.ZERO;
        long totalOrders = stats.get("totalOrders") != null ? Long.parseLong(stats.get("totalOrders").toString()) : 0L;
        long pendingOrders = stats.get("pendingOrders") != null ? Long.parseLong(stats.get("pendingOrders").toString()) : 0L;
        long paidOrders = stats.get("paidOrders") != null ? Long.parseLong(stats.get("paidOrders").toString()) : 0L;

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("totalOrders", totalOrders);
        result.put("pendingOrders", pendingOrders);
        result.put("paidOrders", paidOrders);
        result.put("totalAmount", totalAmount);
        result.put("pendingAmount", pendingAmount);
        result.put("paidAmount", paidAmount);
        result.put("refundAmount", totalRefundAmount);
        result.put("totalRevenue", paidAmount);
        result.put("totalCoupons", couponMapper.selectCount(new LambdaQueryWrapper<>()));
        result.put("refunds", refundMapper.selectCount(new LambdaQueryWrapper<>()));
        if (redisService != null && !result.isEmpty()) {
            redisService.setCacheObject(cacheKey, result, 60L, TimeUnit.SECONDS);
        }
        return result;
    }

    private Map<String, Object> refundView(TrRefundApply item) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", item.getId());
        result.put("refundOrderNo", item.getRefundNo());
        result.put("orderId", item.getOrderId());
        result.put("refundReason", item.getReason());
        result.put("refundChannel", "原支付渠道");
        result.put("refundAmount", cents(item.getRefundAmount()));
        result.put("status", item.getStatus());
        result.put("statusText", item.getStatus() == 0 ? "审核中" : item.getStatus() == 1 ? "已同意退款" : "已拒绝退款");
        result.put("remark", item.getStatus() == 0 ? null : (item.getStatus() == 1 || item.getStatus() == 3));
        result.put("approvalOpinion", item.getAuditRemark());
        result.put("createTime", item.getCreateTime());
        result.put("approveTime", item.getAuditTime());
        result.put("refundedTime", item.getRefundedTime());
        TrOrder order = orderMapper.selectById(item.getOrderId());
        if (order != null) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
            String chCode = order.getPaymentChannel();
            String chName = "在线支付";
            if (chCode != null) {
                com.zhiwen.trade.service.support.payment.PaymentChannelStrategy strategy = paymentStrategyFactory.getStrategy(chCode);
                chName = strategy != null ? strategy.getChannelName() : chCode;
            }
            result.put("payChannel", chName);
            result.put("orderTime", order.getCreateTime() != null ? order.getCreateTime().format(fmt) : "--");
            result.put("paySuccessTime", order.getPaidTime() != null ? order.getPaidTime().format(fmt) : "--");
        } else {
            result.put("payChannel", "在线支付");
            result.put("orderTime", "--");
            result.put("paySuccessTime", "--");
        }
        return result;
    }

    private Map<String, Object> legacyRefundView(TrRefundApply item) {
        Map<String, Object> result = refundView(item);
        TrOrder order = orderMapper.selectById(item.getOrderId());
        result.put("orderNo", order == null ? "" : order.getOrderNo());
        result.put("userId", item.getUserId());
        result.put("userName", "用户" + defaultValue(item.getUserId(), 0L));
        result.put("courseName", "课程");
        result.put("courseCover", "");
        result.put("payAmount", order == null ? moneyText(item.getRefundAmount()) : moneyText(order.getPayableAmount().movePointRight(2)));
        result.put("reason", item.getReason());
        result.put("status", legacyRefundStatusText(item.getStatus()));
        result.put("applyTime", item.getCreateTime());
        result.put("approver", item.getAuditUserId() == null ? null : "管理员");
        result.put("approveTime", item.getAuditTime());
        result.put("rejectReason", item.getStatus() != null && item.getStatus() == 2 ? item.getAuditRemark() : null);
        if (order != null) {
            TrOrderItem detail = itemMapper.selectOne(new LambdaQueryWrapper<TrOrderItem>()
                    .eq(TrOrderItem::getOrderId, order.getId()).orderByAsc(TrOrderItem::getCreateTime).last("limit 1"));
            if (detail != null) {
                result.put("courseName", detail.getCourseName());
                result.put("courseCover", detail.getCourseCoverUrl());
            }
        }
        return result;
    }

    private String moneyText(Object centsValue) {
        BigDecimal centsValueDecimal;
        try { centsValueDecimal = new BigDecimal(String.valueOf(defaultValue(centsValue, 0))); }
        catch (NumberFormatException ignored) { centsValueDecimal = BigDecimal.ZERO; }
        return centsValueDecimal.movePointLeft(2).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private String legacyRefundStatusText(Integer value) {
        return switch (defaultValue(value, 0)) {
            case 0 -> "pending";
            case 1, 3 -> "approved";
            case 2 -> "rejected";
            default -> "pending";
        };
    }

    private Integer legacyRefundStatus(Object value) {
        if (value == null || !StringUtils.hasText(String.valueOf(value))) return null;
        if (value instanceof Number number) return number.intValue();
        return switch (String.valueOf(value).toLowerCase()) {
            case "pending" -> 0;
            case "approved" -> 1;
            case "rejected" -> 2;
            default -> intValue(value);
        };
    }
}

