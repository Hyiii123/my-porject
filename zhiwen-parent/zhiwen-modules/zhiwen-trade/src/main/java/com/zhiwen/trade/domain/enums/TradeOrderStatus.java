package com.zhiwen.trade.domain.enums;

/**
 * 交易订单、退款与旧端兼容状态统一枚举，消除多处魔法数字漂移。
 */
public enum TradeOrderStatus {
    UNPAID(0, 1, "待支付"),
    PAID(1, 4, "已完成"),
    REFUNDING(2, 2, "退款中"),
    REFUNDED(3, 6, "已退款"),
    CANCELLED(4, 3, "已关闭");

    private final int dbCode;
    private final int legacyCode;
    private final String label;

    TradeOrderStatus(int dbCode, int legacyCode, String label) {
        this.dbCode = dbCode;
        this.legacyCode = legacyCode;
        this.label = label;
    }

    public int getDbCode() {
        return dbCode;
    }

    public int getLegacyCode() {
        return legacyCode;
    }

    public String getLabel() {
        return label;
    }

    public static TradeOrderStatus fromDbCode(Integer dbCode) {
        if (dbCode == null) return UNPAID;
        for (TradeOrderStatus s : values()) {
            if (s.dbCode == dbCode) return s;
        }
        return CANCELLED;
    }

    public static int toLegacyCode(Integer dbCode) {
        return fromDbCode(dbCode).legacyCode;
    }

    public static String legacyLabel(int legacyCode) {
        if (legacyCode == 5) return "已报名";
        for (TradeOrderStatus s : values()) {
            if (s.legacyCode == legacyCode) return s.label;
        }
        return "未知";
    }
}
