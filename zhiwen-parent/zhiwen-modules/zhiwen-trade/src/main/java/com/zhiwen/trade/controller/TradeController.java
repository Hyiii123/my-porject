package com.zhiwen.trade.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.trade.service.ITradeCouponService;
import com.zhiwen.trade.service.ITradeOrderService;
import com.zhiwen.trade.service.ITradePaymentService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 用户端优惠券、购物车、订单、支付和退款兼容接口。 */
@RestController
public class TradeController extends BaseController {

    private final ITradeCouponService couponService;
    private final ITradeOrderService orderService;
    private final ITradePaymentService paymentService;

    public TradeController(ITradeCouponService couponService,
                           ITradeOrderService orderService,
                           ITradePaymentService paymentService) {
        this.couponService = couponService;
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @GetMapping({"/coupons/list", "/coupons/page"})
    public AjaxResult coupons(@RequestParam Map<String, Object> params) {
        if (params != null && (params.containsKey("pageNo") || params.containsKey("pageSize")
                || params.containsKey("keyword") || params.containsKey("type"))) {
            return success(couponService.pageLegacyCoupons(params));
        }
        return success(couponService.collectableCoupons());
    }

    @GetMapping("/coupons/{id}")
    public AjaxResult coupon(@PathVariable Long id) {
        return success(couponService.coupon(id));
    }

    /** 旧管理端优惠券新增入口，继续沿用 /prs/coupons 路径。 */
    @RequiresPermissions("trade:coupon:add")
    @PostMapping({"/coupons", "/coupon"})
    public AjaxResult addCoupon(@RequestBody(required = false) Map<String, Object> body) {
        return success(couponService.saveLegacyCoupon(body == null ? Map.of() : body));
    }

    @PutMapping({"/coupons/{id}", "/coupon/{id}"})
    @RequiresPermissions("trade:coupon:edit")
    public AjaxResult updateCoupon(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        Map<String, Object> value = body == null ? new LinkedHashMap<>() : new LinkedHashMap<>(body);
        value.put("id", id);
        return success(couponService.saveLegacyCoupon(value));
    }

    @DeleteMapping({"/coupons/{id}", "/coupon/{id}"})
    @RequiresPermissions("trade:coupon:remove")
    public AjaxResult deleteCoupon(@PathVariable Long id) {
        couponService.deleteCoupon(id);
        return success();
    }

    @PutMapping("/coupons/{id}/pause")
    @RequiresPermissions("trade:coupon:edit")
    public AjaxResult pauseCoupon(@PathVariable Long id) {
        return success(couponService.setCouponStatus(id, 0));
    }

    @PutMapping("/coupons/{id}/issue")
    @RequiresPermissions("trade:coupon:edit")
    public AjaxResult issueCoupon(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        return success(couponService.setCouponStatus(id, 1));
    }

    @GetMapping("/codes/page")
    @RequiresPermissions("trade:coupon:list")
    public AjaxResult couponCodes(@RequestParam Map<String, Object> params) {
        return success(couponService.pageCouponCodes(params));
    }

    @RequiresLogin
    @GetMapping("/user-coupons/page")
    public AjaxResult userCoupons(@RequestParam Map<String, Object> params) {
        return success(couponService.userCoupons(params));
    }

    @RequiresLogin
    @PostMapping("/user-coupons/{id}/receive")
    public AjaxResult receive(@PathVariable Long id) {
        return success(couponService.receiveCoupon(id));
    }

    @RequiresLogin
    @PostMapping("/user-coupons/{code}/exchange")
    public AjaxResult exchange(@PathVariable String code) {
        return success(couponService.exchangeCoupon(code));
    }

    @RequiresLogin
    @GetMapping("/carts")
    public AjaxResult carts() {
        return success(orderService.carts());
    }

    @RequiresLogin
    @PostMapping("/carts")
    public AjaxResult addCart(@RequestBody Map<String, Object> body) {
        return success(orderService.addCart(body));
    }

    @RequiresLogin
    @DeleteMapping("/carts")
    public AjaxResult removeCarts(@RequestParam(required = false) String ids) {
        orderService.removeCarts(ids);
        return success();
    }

    @RequiresLogin
    @GetMapping({"/orders/token", "/orders/idempotency-token"})
    public AjaxResult orderToken() {
        return success(Map.of("token", orderService.createOrderToken()));
    }

    @RequiresLogin
    @GetMapping("/orders/page")
    public AjaxResult orders(@RequestParam Map<String, Object> params) {
        return success(orderService.listOrders(params, false));
    }

    @RequiresLogin
    @GetMapping("/orders/{id}")
    public AjaxResult order(@PathVariable Long id) {
        return success(orderService.order(id));
    }

    @RequiresLogin
    @GetMapping("/orders/prePlaceOrder")
    public AjaxResult prePlaceOrder(@RequestParam Map<String, Object> params) {
        return success(orderService.prePlaceOrder(params));
    }

    @RequiresLogin
    @PostMapping("/orders/placeOrder")
    public AjaxResult placeOrder(@RequestBody Map<String, Object> body) {
        return success(orderService.placeOrder(body));
    }

    @RequiresLogin
    @PostMapping("/orders/freeCourse/{courseId}")
    public AjaxResult freeCourse(@PathVariable Long courseId) {
        return success(orderService.freeCourse(courseId));
    }

    @RequiresLogin
    @PostMapping("/seckill/courses/{courseId}")
    public AjaxResult seckillCourse(@PathVariable Long courseId) {
        return success(orderService.seckillCourse(courseId));
    }

    @RequiresLogin
    @PutMapping("/orders/{id}/cancel")
    public AjaxResult cancel(@PathVariable Long id) {
        return success(orderService.cancelOrder(id));
    }

    @RequiresLogin
    @DeleteMapping("/orders/{id}")
    public AjaxResult delete(@PathVariable Long id) {
        orderService.deleteOrder(id);
        return success();
    }

    @GetMapping("/pay/channels")
    public AjaxResult paymentChannels() {
        return success(paymentService.paymentChannels());
    }

    @RequiresLogin
    @PostMapping("/pay/order")
    public AjaxResult createPayment(@RequestBody Map<String, Object> body) {
        return success(paymentService.createPayment(body));
    }

    /** 仅供本地及演示沙箱使用，模拟第三方支付成功回调。 */
    @RequiresLogin
    @PostMapping({"/pay/order/{orderId}/demo-success", "/pay/order/{orderId}/simulate"})
    public AjaxResult simulatePayment(@PathVariable Long orderId) {
        return success(paymentService.simulatePayment(orderId));
    }

    @RequiresLogin
    @GetMapping("/orders/{orderId}/status")
    public AjaxResult paymentState(@PathVariable Long orderId) {
        return success(paymentService.paymentState(orderId));
    }

    @RequiresLogin
    @PostMapping("/refund-apply")
    public AjaxResult applyRefund(@RequestBody Map<String, Object> body) {
        return success(paymentService.applyRefund(body));
    }

    @RequiresLogin
    @GetMapping("/refund-apply/detail/{id}")
    public AjaxResult refund(@PathVariable Long id) {
        return success(paymentService.refund(id));
    }

    @GetMapping("/order-details/page")
    @RequiresPermissions("trade:order:list")
    public AjaxResult orderDetails(@RequestParam Map<String, Object> params) {
        return success(orderService.pageLegacyOrderDetails(params));
    }

    @GetMapping("/order-details/{id}")
    @RequiresPermissions("trade:order:list")
    public AjaxResult orderDetail(@PathVariable Long id) {
        return success(orderService.legacyOrderDetail(id));
    }

    @GetMapping("/refund-apply/page")
    @RequiresPermissions("trade:refund:list")
    public AjaxResult refundPage(@RequestParam Map<String, Object> params) {
        return success(paymentService.pageLegacyRefunds(params));
    }

    @GetMapping("/refund-apply/{id}")
    @RequiresPermissions("trade:refund:list")
    public AjaxResult refundLegacy(@PathVariable Long id) {
        return success(paymentService.legacyRefundViewForApi(id));
    }

    @PutMapping("/refund-apply/approval")
    @RequiresPermissions("trade:refund:edit")
    public AjaxResult refundApproval(@RequestBody Map<String, Object> body) {
        return success(paymentService.approveRefund(body));
    }

    @GetMapping("/refund-apply/next")
    @RequiresPermissions("trade:refund:list")
    public AjaxResult nextRefund() {
        return success(paymentService.nextRefund());
    }
}
