package com.zhiwen.trade.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.utils.CsvExportUtils;
import com.zhiwen.common.core.utils.ParamUtils;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.common.security.utils.SecurityUtils;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 交易商业化闭环：电子发票申请/审核、会员权益订阅、讲师分润结算、拼团活动与 BI 转化漏斗。
 */
@RestController
@RequestMapping("/trade-growth")
public class TradeGrowthController extends BaseController {

    private final JdbcTemplate jdbcTemplate;

    public TradeGrowthController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private Long uid() {
        Long id = SecurityUtils.getUserId();
        if (id == null || id <= 0) throw new ServiceException("请先登录");
        return id;
    }

    /** 公开会员套餐列表 */
    @GetMapping("/plans")
    public AjaxResult plans() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, code, name, price_amount AS priceAmount, duration_days AS durationDays, "
                        + "interview_quota_daily AS interviewQuotaDaily, ai_chat_quota_daily AS aiChatQuotaDaily, "
                        + "features_json AS featuresJson, badge, status FROM tr_membership_plan WHERE status = 1 ORDER BY price_amount ASC"));
    }

    @RequiresLogin
    @GetMapping("/membership/my")
    public AjaxResult myMembership() {
        Long userId = uid();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, plan_code AS planCode, plan_name AS planName, paid_amount AS paidAmount, order_no AS orderNo, "
                        + "DATE_FORMAT(start_at, '%Y-%m-%d %H:%i') AS startAt, DATE_FORMAT(expire_at, '%Y-%m-%d %H:%i') AS expireAt, status "
                        + "FROM tr_user_membership WHERE user_id = ? AND status = 1 AND expire_at > NOW() ORDER BY expire_at DESC LIMIT 1",
                userId);
        return success(rows.isEmpty() ? Map.of("active", false, "planCode", "free", "planName", "基础自学版") : Map.of("active", true, "detail", rows.get(0)));
    }

    @org.springframework.beans.factory.annotation.Value("${zhiwen.trade.demo-mode:${ZW_TRADE_DEMO_ENABLED:false}}")
    private boolean tradeDemoMode;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.trade.default-commission-rate:70}")
    private BigDecimal defaultCommissionRate;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.trade.export-limit:2000}")
    private int exportLimit;

    /** 订阅开通（显式特性开关 ZW_TRADE_DEMO_ENABLED 控制演示直通，默认关闭，严禁依赖 Profile 名称） */
    @RequiresLogin
    @PostMapping("/membership/subscribe")
    public AjaxResult subscribe(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        String code = str(body, "planCode");
        if (!StringUtils.hasText(code) || "free".equalsIgnoreCase(code.trim())) {
            throw new ServiceException("请选择有效的付费会员套餐");
        }
        if (!tradeDemoMode && !SecurityUtils.isAdmin(userId)) {
            throw new ServiceException("当前环境已关闭零支付演示订阅，请通过正式支付订单完成会员开通");
        }
        List<Map<String, Object>> pRows = jdbcTemplate.queryForList(
                "SELECT code, name, price_amount, duration_days FROM tr_membership_plan WHERE code = ? AND status = 1 AND price_amount > 0", code.trim());
        if (pRows.isEmpty()) throw new ServiceException("套餐不存在或不可直接订阅");
        Map<String, Object> plan = pRows.get(0);
        int days = ((Number) plan.get("duration_days")).intValue();
        BigDecimal priceAmount = new BigDecimal(String.valueOf(plan.get("price_amount")));
        String orderNo = "VIP" + com.baomidou.mybatisplus.core.toolkit.IdWorker.getIdStr();
        LocalDateTime now = LocalDateTime.now();
        jdbcTemplate.update(
                "INSERT INTO tr_user_membership (user_id, plan_code, plan_name, paid_amount, order_no, start_at, expire_at, status) VALUES (?, ?, ?, ?, ?, ?, ?, 1)",
                userId, plan.get("code"), plan.get("name"), priceAmount, orderNo, now, now.plusDays(days));
        return AjaxResult.success("演示订阅已开通（实时扩容 AI 每日配额）", Map.of("orderNo", orderNo, "planName", plan.get("name"), "expireAt", now.plusDays(days).toString()));
    }

    /** 学员电子发票申请 */
    @RequiresLogin
    @PostMapping("/invoices/apply")
    public AjaxResult applyInvoice(@RequestBody Map<String, Object> body) {
        Long userId = uid();
        Long orderId = Long.valueOf(String.valueOf(body.get("orderId")));
        String title = str(body, "invoiceTitle");
        String email = str(body, "email");
        if (!StringUtils.hasText(title) || !StringUtils.hasText(email)) {
            throw new ServiceException("发票抬头与接收邮箱不能为空");
        }
        List<Map<String, Object>> orders = jdbcTemplate.queryForList(
                "SELECT id, order_no, paid_amount, order_status, payment_status FROM tr_order WHERE id = ? AND user_id = ? AND del_flag = 0",
                orderId, userId);
        if (orders.isEmpty()) throw new ServiceException("订单不存在或无权操作");
        Map<String, Object> ord = orders.get(0);
        int status = ((Number) ord.get("order_status")).intValue();
        int payStatus = ord.get("payment_status") instanceof Number n ? n.intValue() : 0;
        BigDecimal paidAmount = ord.get("paid_amount") instanceof BigDecimal b ? b : BigDecimal.ZERO;
        if (status != 1 && status != 2 || payStatus != 1 || paidAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ServiceException("仅已实付且未关闭/未退款的订单可申请开票");
        }
        List<Map<String, Object>> existingInv = jdbcTemplate.queryForList(
                "SELECT status FROM tr_invoice_apply WHERE order_id = ? LIMIT 1", orderId);
        if (!existingInv.isEmpty() && Integer.valueOf(1).equals(((Number) existingInv.get(0).get("status")).intValue())) {
            throw new ServiceException("该订单电子发票已开具，无法修改抬头或税号");
        }

        jdbcTemplate.update(
                "INSERT INTO tr_invoice_apply (user_id, order_id, order_no, title_type, invoice_title, tax_no, email, amount, status) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0) "
                        + "ON DUPLICATE KEY UPDATE invoice_title=IF(status=1, invoice_title, VALUES(invoice_title)), "
                        + "tax_no=IF(status=1, tax_no, VALUES(tax_no)), email=IF(status=1, email, VALUES(email)), status=IF(status=1, 1, 0)",
                userId, orderId, ord.get("order_no"),
                StringUtils.hasText(str(body, "titleType")) ? str(body, "titleType") : "personal",
                title, str(body, "taxNo"), email, paidAmount);
        return AjaxResult.success("电子发票申请已提交，审核开具后发送至 " + email);
    }

    @RequiresLogin
    @GetMapping("/invoices/my")
    public AjaxResult myInvoices() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, invoice_no AS invoiceNo, order_id AS orderId, order_no AS orderNo, title_type AS titleType, "
                        + "invoice_title AS invoiceTitle, tax_no AS taxNo, email, amount, status, remark, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i') AS createTime, DATE_FORMAT(handle_time, '%Y-%m-%d %H:%i') AS handleTime "
                        + "FROM tr_invoice_apply WHERE user_id = ? ORDER BY id DESC",
                uid()));
    }

    /** ===== 管理端：发票审核 / 讲师分润 / 拼团 / BI 转化漏斗 ===== */
    @RequiresPermissions("trade:order:list")
    @GetMapping("/admin/invoices")
    public AjaxResult adminInvoices() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, invoice_no AS invoiceNo, user_id AS userId, order_id AS orderId, order_no AS orderNo, "
                        + "title_type AS titleType, invoice_title AS invoiceTitle, tax_no AS taxNo, email, amount, status, remark, "
                        + "DATE_FORMAT(create_time, '%Y-%m-%d %H:%i') AS createTime FROM tr_invoice_apply ORDER BY FIELD(status,0,1,2), id DESC"));
    }

    @RequiresPermissions("trade:order:edit")
    @PutMapping("/admin/invoices/{id}/handle")
    public AjaxResult handleInvoice(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        int status = ((Number) body.get("status")).intValue();
        if (status != 1 && status != 2) throw new ServiceException("非法审核状态");
        String invoiceNo = status == 1 ? (StringUtils.hasText(str(body, "invoiceNo")) ? str(body, "invoiceNo") : "INV-" + com.baomidou.mybatisplus.core.toolkit.IdWorker.getIdStr()) : null;
        int affected = jdbcTemplate.update(
                "UPDATE tr_invoice_apply SET status = ?, invoice_no = ?, remark = ?, handle_time = NOW() WHERE id = ? AND status = 0",
                status, invoiceNo, str(body, "remark"), id);
        if (affected != 1) throw new ServiceException("该发票申请已处理，请勿重复操作");
        return AjaxResult.success(status == 1 ? "已开具电子发票" : "已驳回申请");
    }

    @RequiresPermissions("trade:order:list")
    @GetMapping("/admin/settlements")
    public AjaxResult settlements() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, teacher_id AS teacherId, teacher_name AS teacherName, period_month AS periodMonth, "
                        + "gross_amount AS grossAmount, commission_rate AS commissionRate, net_amount AS netAmount, status, remark, "
                        + "DATE_FORMAT(settled_at, '%Y-%m-%d %H:%i') AS settledAt FROM tr_instructor_settlement ORDER BY id DESC"));
    }

    @RequiresPermissions("trade:order:edit")
    @PostMapping("/admin/settlements")
    public AjaxResult createSettlement(@RequestBody Map<String, Object> body) {
        Object teacherIdRaw = body.get("teacherId");
        long teacherId;
        try {
            teacherId = teacherIdRaw == null ? 0L : Long.parseLong(String.valueOf(teacherIdRaw).trim());
        } catch (NumberFormatException ex) {
            teacherId = 0L;
        }
        if (teacherId <= 0L) {
            throw new ServiceException("请先选择要结算的讲师");
        }
        String periodMonth = str(body, "periodMonth");
        if (!StringUtils.hasText(periodMonth)) {
            periodMonth = java.time.YearMonth.now().toString();
        }
        BigDecimal gross = new BigDecimal(String.valueOf(body.getOrDefault("grossAmount", 0)));
        BigDecimal rate = body.get("commissionRate") != null && StringUtils.hasText(String.valueOf(body.get("commissionRate")))
                ? new BigDecimal(String.valueOf(body.get("commissionRate")))
                : (defaultCommissionRate != null ? defaultCommissionRate : BigDecimal.valueOf(70));
        if (gross.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.ZERO) < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ServiceException("结算金额须非负且分成比例须在 0~100 之间");
        }
        BigDecimal net = gross.multiply(rate).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        jdbcTemplate.update(
                "INSERT INTO tr_instructor_settlement (teacher_id, teacher_name, period_month, gross_amount, commission_rate, net_amount, status, remark) "
                        + "VALUES (?, ?, ?, ?, ?, ?, 0, ?) ON DUPLICATE KEY UPDATE "
                        + "gross_amount=IF(status=1, gross_amount, VALUES(gross_amount)), "
                        + "commission_rate=IF(status=1, commission_rate, VALUES(commission_rate)), "
                        + "net_amount=IF(status=1, net_amount, VALUES(net_amount))",
                teacherId,
                str(body, "teacherName"), periodMonth, gross, rate, net, str(body, "remark"));
        return AjaxResult.success("分润账单已生成");
    }

    @RequiresPermissions("trade:order:edit")
    @PutMapping("/admin/settlements/{id}/settle")
    public AjaxResult settle(@PathVariable Long id) {
        int affected = jdbcTemplate.update("UPDATE tr_instructor_settlement SET status = 1, settled_at = NOW() WHERE id = ? AND status = 0", id);
        if (affected != 1) throw new ServiceException("该分润账单已结算或不存在");
        return AjaxResult.success("已标记结算打款");
    }

    @RequiresPermissions("trade:order:list")
    @GetMapping("/admin/campaigns")
    public AjaxResult campaigns() {
        return success(jdbcTemplate.queryForList(
                "SELECT id, title, course_id AS courseId, course_name AS courseName, original_amount AS originalAmount, "
                        + "group_price_amount AS groupPriceAmount, group_size AS groupSize, "
                        + "DATE_FORMAT(start_at, '%Y-%m-%d %H:%i') AS startAt, DATE_FORMAT(end_at, '%Y-%m-%d %H:%i') AS endAt, status "
                        + "FROM tr_group_buy_campaign ORDER BY id DESC"));
    }

    @RequiresPermissions("trade:order:edit")
    @PostMapping("/admin/campaigns")
    public AjaxResult saveCampaign(@RequestBody Map<String, Object> body) {
        BigDecimal orig = new BigDecimal(String.valueOf(body.getOrDefault("originalAmount", 0)));
        BigDecimal grp = new BigDecimal(String.valueOf(body.getOrDefault("groupPriceAmount", 0)));
        if (orig.compareTo(BigDecimal.ZERO) < 0 || grp.compareTo(BigDecimal.ZERO) < 0) {
            throw new ServiceException("活动金额不能为负数");
        }
        jdbcTemplate.update(
                "INSERT INTO tr_group_buy_campaign (title, course_id, course_name, original_amount, group_price_amount, group_size, status) VALUES (?, ?, ?, ?, ?, ?, 1)",
                str(body, "title"),
                body.get("courseId") != null && !"".equals(String.valueOf(body.get("courseId"))) ? Long.valueOf(String.valueOf(body.get("courseId"))) : null,
                str(body, "courseName"), orig, grp,
                Math.max(2, Integer.parseInt(String.valueOf(body.getOrDefault("groupSize", 2)))));
        return AjaxResult.success("拼团活动已发布");
    }

    /** 商业化 BI 漏斗与课程 ROI 真实统计（排除已取消订单 status=4） */
    @RequiresPermissions("trade:order:list")
    @GetMapping("/admin/bi-overview")
    public AjaxResult biOverview() {
        Integer totalOrders = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tr_order WHERE del_flag = 0", Integer.class);
        Integer paidOrders = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tr_order WHERE del_flag = 0 AND order_status IN (1, 2) AND payment_status = 1", Integer.class);
        BigDecimal revenue = jdbcTemplate.queryForObject("SELECT COALESCE(SUM(paid_amount), 0) FROM tr_order WHERE del_flag = 0 AND order_status IN (1, 2) AND payment_status = 1", BigDecimal.class);
        Integer refunds = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tr_refund_apply", Integer.class);
        Integer couponsUsed = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM mkt_user_coupon WHERE status = 1", Integer.class);
        Integer invoicesPending = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tr_invoice_apply WHERE status = 0", Integer.class);
        Integer vipActive = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM tr_user_membership WHERE status = 1 AND expire_at > NOW()", Integer.class);
        Integer payingUsers = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT user_id) FROM tr_order WHERE del_flag = 0 AND order_status IN (1, 2) AND payment_status = 1", Integer.class);
        Integer repeatUsers = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM (SELECT user_id FROM tr_order WHERE del_flag = 0 AND order_status IN (1, 2) AND payment_status = 1 GROUP BY user_id HAVING COUNT(*) >= 2) t", Integer.class);

        List<Map<String, Object>> topCourses = jdbcTemplate.queryForList(
                "SELECT course_name AS courseName, COUNT(*) AS orders, SUM(payable_amount) AS gmv "
                        + "FROM tr_order_item GROUP BY course_name ORDER BY gmv DESC LIMIT 8");

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalOrders", totalOrders != null ? totalOrders : 0);
        data.put("paidOrders", paidOrders != null ? paidOrders : 0);
        data.put("totalRevenue", revenue != null ? revenue : BigDecimal.ZERO);
        data.put("refundCount", refunds != null ? refunds : 0);
        data.put("couponsUsed", couponsUsed != null ? couponsUsed : 0);
        data.put("invoicesPending", invoicesPending != null ? invoicesPending : 0);
        data.put("vipActive", vipActive != null ? vipActive : 0);
        data.put("payingUsers", payingUsers != null ? payingUsers : 0);
        data.put("repeatUsers", repeatUsers != null ? repeatUsers : 0);
        data.put("topCourses", topCourses);
        return success(data);
    }

    @RequiresPermissions("trade:order:list")
    @GetMapping("/admin/export/orders")
    public ResponseEntity<byte[]> exportOrders() {
        int safeLimit = Math.max(1, Math.min(exportLimit > 0 ? exportLimit : 2000, 10000));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT order_no, user_id, total_amount, discount_amount, paid_amount, order_status, DATE_FORMAT(create_time, '%Y-%m-%d %H:%i:%s') AS create_time FROM tr_order WHERE del_flag = 0 ORDER BY id DESC LIMIT ?",
                safeLimit);
        return CsvExportUtils.exportMapRows(
                "orders-bi.csv",
                "订单号,用户ID,原价(元),优惠(元),实付(元),状态码,创建时间",
                rows,
                "order_no", "user_id", "total_amount", "discount_amount", "paid_amount", "order_status", "create_time");
    }

    private static String str(Map<String, Object> m, String key) {
        return ParamUtils.defaultText(m == null ? null : m.get(key), "");
    }
}
