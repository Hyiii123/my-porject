package com.zhiwen.trade.service.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.utils.ParamUtils;
import com.zhiwen.common.security.utils.SecurityUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 交易服务通用辅助工具类（通用类型解析委托至 ParamUtils）
 */
public final class TradeUtils {

    private TradeUtils() {
    }

    public static BigDecimal cents(BigDecimal value) {
        return defaultValue(value, BigDecimal.ZERO).movePointRight(2).setScale(0, RoundingMode.HALF_UP);
    }

    public static Map<String, Object> pageView(long total, List<?> list) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("list", list);
        return result;
    }

    public static long safePage(long value) {
        return value < 1 ? 1 : Math.min(value, 100000);
    }

    public static long safeSize(long value) {
        return value < 1 ? 10 : Math.min(value, 200);
    }

    public static <T> T defaultValue(T value, T fallback) {
        return value == null ? fallback : value;
    }

    public static Long longValue(Object value) {
        return ParamUtils.longValue(value);
    }

    public static List<Long> longValues(Object value) {
        if (value == null) {
            return List.of();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(ParamUtils::longValue).filter(Objects::nonNull).toList();
        }
        return Arrays.stream(String.valueOf(value).split(","))
                .map(ParamUtils::longValue)
                .filter(Objects::nonNull)
                .toList();
    }

    public static Integer intValue(Object value) {
        return ParamUtils.intValue(value, null);
    }

    public static int intValue(Object value, int fallback) {
        return ParamUtils.intValue(value, fallback);
    }

    public static long number(Map<String, ?> map, String key, long fallback) {
        Long parsed = map == null ? null : ParamUtils.longValue(map.get(key));
        return parsed == null ? fallback : parsed;
    }

    public static boolean bool(Object value) {
        return ParamUtils.boolValue(value);
    }

    public static String defaultText(Object value, String fallback) {
        return ParamUtils.defaultText(value, fallback);
    }

    public static void require(boolean condition, String message) {
        if (!condition) {
            throw new ServiceException(message);
        }
    }

    public static Long currentUserId() {
        Long value = SecurityUtils.getUserId();
        return value == null || value < 1 ? null : value;
    }

    public static Long requireCurrentUserId() {
        Long value = currentUserId();
        if (value == null) {
            throw new ServiceException("请先登录", 401);
        }
        return value;
    }

    public static long newId() {
        return IdWorker.getId();
    }
}
