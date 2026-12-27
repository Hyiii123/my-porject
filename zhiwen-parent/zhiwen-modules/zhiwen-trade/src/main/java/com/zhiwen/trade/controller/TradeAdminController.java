package com.zhiwen.trade.controller;

import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.trade.domain.MktCoupon;
import com.zhiwen.trade.service.ITradeCouponService;
import com.zhiwen.trade.service.ITradeOrderService;
import com.zhiwen.trade.service.ITradePaymentService;
import java.util.HashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 交易管理端接口。 */
@RestController
@RequestMapping("/admin")
public class TradeAdminController extends BaseController {

    private final ITradeCouponService couponService;
    private final ITradeOrderService orderService;
    private final ITradePaymentService paymentService;

    public TradeAdminController(ITradeCouponService couponService,
                                ITradeOrderService orderService,
                                ITradePaymentService paymentService) {
        this.couponService = couponService;
        this.orderService = orderService;
        this.paymentService = paymentService;
    }

    @RequiresPermissions("trade:coupon:list")
    @GetMapping("/coupons/list")
    public TableDataInfo coupons(@RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status, @RequestParam(defaultValue = "1") long pageNo,
            @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(couponService.pageCoupons(keyword, status, pageNo, pageSize));
    }

    @RequiresPermissions("trade:coupon:add")
    @PostMapping("/coupons")
    public AjaxResult add(@RequestBody MktCoupon value) {
        return success(couponService.saveCoupon(value));
    }

    @RequiresPermissions("trade:coupon:edit")
    @PutMapping("/coupons")
    public AjaxResult edit(@RequestBody MktCoupon value) {
        return success(couponService.saveCoupon(value));
    }

    @RequiresPermissions("trade:order:list")
    @GetMapping("/orders/list")
    public TableDataInfo orders(@RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long pageNo, @RequestParam(defaultValue = "10") long pageSize) {
        Map<String, Object> params = new HashMap<>();
        params.put("status", status);
        params.put("pageNo", pageNo);
        params.put("pageSize", pageSize);
        return getDataTable(orderService.listOrders(params, true));
    }

    @RequiresPermissions("trade:refund:list")
    @GetMapping("/refunds/list")
    public TableDataInfo refunds(@RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") long pageNo, @RequestParam(defaultValue = "10") long pageSize) {
        return getDataTable(paymentService.pageRefunds(status, pageNo, pageSize));
    }

    @RequiresPermissions("trade:statistics:view")
    @GetMapping("/statistics/overview")
    public AjaxResult statistics() {
        return success(paymentService.statistics());
    }
}
