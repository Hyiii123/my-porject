package com.zhiwen.trade.service.support.coupon.strategy;

import com.zhiwen.trade.domain.MktCoupon;
import com.zhiwen.trade.service.support.coupon.CouponDiscountStrategy;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

import static com.zhiwen.trade.service.support.TradeUtils.defaultValue;

/**
 * 百分比打折折扣策略 (Percentage Discount Strategy, discountType=2)
 */
@Component
public class PercentageDiscountStrategy implements CouponDiscountStrategy {

    public static final int DISCOUNT_TYPE = 2;

    @Override
    public boolean supports(Integer discountType) {
        return discountType != null && discountType == DISCOUNT_TYPE;
    }

    @Override
    public BigDecimal calculateDiscount(BigDecimal total, MktCoupon coupon) {
        BigDecimal value = defaultValue(coupon.getDiscountValue(), BigDecimal.ZERO);
        // 统一契约：discount_type=2 时 discount_value 严格为折数 (0, 10)，例如 8.00 代表 8 折、8.50 代表 8.5 折
        // 消除按 >10 / >1 猜测单位导致 10=无优惠、11=1.1折(-89%) 的资金错算漏洞
        if (value.compareTo(BigDecimal.ZERO) <= 0 || value.compareTo(BigDecimal.TEN) >= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal discountRate = value.divide(BigDecimal.TEN, 4, RoundingMode.HALF_UP);

        BigDecimal discount = total.multiply(BigDecimal.ONE.subtract(discountRate));
        if (coupon.getMaxDiscountAmount() != null && coupon.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
            discount = discount.min(coupon.getMaxDiscountAmount());
        }
        return discount.max(BigDecimal.ZERO).min(total);
    }

    @Override
    public int getOrder() {
        return 10; // 优先精确匹配
    }
}
