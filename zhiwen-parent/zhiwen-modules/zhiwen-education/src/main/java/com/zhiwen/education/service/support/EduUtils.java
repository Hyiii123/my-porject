package com.zhiwen.education.service.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.utils.ParamUtils;
import com.zhiwen.common.security.utils.SecurityUtils;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 教育服务通用工具与类型转换助手（通用解析委托至 ParamUtils）
 */
public final class EduUtils {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private EduUtils() {
    }

    public static String cleanHtmlTags(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.replaceAll("<[^>]*>", "").replaceAll("&[a-zA-Z]{1,10};", " ").trim();
    }

    public static void require(boolean condition, String message) {
        if (!condition) {
            throw new ServiceException(message);
        }
    }

    public static long newId() {
        return IdWorker.getId();
    }

    public static Long currentUserId() {
        Long value = SecurityUtils.getUserId();
        return value == null || value < 1 ? null : value;
    }

    public static Long requireCurrentUserId() {
        Long value = SecurityUtils.getUserId();
        if (value == null || value < 1) {
            throw new ServiceException("当前操作需要登录，请先登录");
        }
        return value;
    }

    public static String currentUserName() {
        return StringUtils.hasText(SecurityUtils.getUsername()) ? SecurityUtils.getUsername() : "学习者";
    }

    public static BigDecimal moneyCents(BigDecimal value) {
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

    public static long number(Map<String, ?> params, String key, long fallback) {
        Long parsed = params == null ? null : ParamUtils.longValue(params.get(key));
        return parsed == null ? fallback : parsed;
    }

    public static Long longValue(Object value) {
        return ParamUtils.longValue(value);
    }

    public static Long firstLong(Object value) {
        if (value instanceof List<?> list) {
            return list.isEmpty() ? null : firstLong(list.get(list.size() - 1));
        }
        if (value != null && value.getClass().isArray()) {
            Object[] array = (Object[]) value;
            return array.length == 0 ? null : firstLong(array[array.length - 1]);
        }
        return longValue(value);
    }

    public static int intValue(Object value, int fallback) {
        return ParamUtils.intValue(value, fallback);
    }

    public static BigDecimal decimalValue(Object value, BigDecimal fallback) {
        if (value == null || !StringUtils.hasText(String.valueOf(value))) {
            return fallback;
        }
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public static BigDecimal moneyYuan(Object value, BigDecimal fallback) {
        BigDecimal cents = decimalValue(value, null);
        return cents == null ? fallback : cents.movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
    }

    public static int durationSeconds(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return fallback;
        }
        if (text.contains(":")) {
            String[] parts = text.split(":");
            try {
                int seconds = Integer.parseInt(parts[parts.length - 1]);
                int minutes = parts.length > 1 ? Integer.parseInt(parts[parts.length - 2]) : 0;
                int hours = parts.length > 2 ? Integer.parseInt(parts[parts.length - 3]) : 0;
                return hours * 3600 + minutes * 60 + seconds;
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return intValue(text, fallback);
    }

    public static int durationSeconds(LocalDateTime startedAt, LocalDateTime submittedAt) {
        if (startedAt == null || submittedAt == null || submittedAt.isBefore(startedAt)) {
            return 0;
        }
        long seconds = Duration.between(startedAt, submittedAt).getSeconds();
        return seconds > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) seconds;
    }

    public static int catalogType(Map<String, ?> source, int fallback) {
        int value = intValue(source.get("catalogType"), intValue(source.get("type"), fallback));
        return value < 1 ? fallback : value;
    }

    public static Object unwrapData(Object payload) {
        if (payload instanceof Map<?, ?> map) {
            if (map.containsKey("datas")) return map.get("datas");
            if (map.containsKey("data")) return map.get("data");
            if (map.containsKey("list")) return map.get("list");
        }
        return payload;
    }

    public static List<Map<String, ?>> mapList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Map<String, ?>> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                result.add(castMap(map));
            }
        }
        return result;
    }

    public static List<?> listValues(Object value) {
        if (value instanceof List<?> list) {
            return list;
        }
        if (value == null) {
            return List.of();
        }
        String text = String.valueOf(value);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        if (text.startsWith("[") && text.endsWith("]")) {
            try {
                return OBJECT_MAPPER.readValue(text, List.class);
            } catch (Exception ignored) {
            }
        }
        return Arrays.stream(text.split(",|，|、")).map(String::trim).filter(StringUtils::hasText).toList();
    }

    public static boolean isQuestionBankQuery(Map<String, ?> params) {
        if (params == null) {
            return false;
        }
        return params.containsKey("type") || params.containsKey("questionType")
                || params.containsKey("categoryId") || bool(params.get("isBank"));
    }

    public static String normalizeQuestionType(String value) {
        if (!StringUtils.hasText(value)) {
            return value;
        }
        return switch (value) {
            case "single", "single_choice", "1" -> "single";
            case "multiple", "multiple_choice", "2" -> "multiple";
            case "judge", "判断", "3", "4" -> "judge";
            case "fill", "blank", "5" -> "blank";
            default -> value;
        };
    }

    public static int legacyQuestionType(String value) {
        if (!StringUtils.hasText(value)) {
            return 1;
        }
        return switch (normalizeQuestionType(value)) {
            case "single" -> 1;
            case "multiple" -> 2;
            case "judge" -> 4;
            case "blank", "fill", "essay" -> 5;
            default -> intValue(value, 5);
        };
    }

    public static boolean bool(Object value) {
        return ParamUtils.boolValue(value);
    }

    public static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    public static String defaultText(Object value, String fallback) {
        return ParamUtils.defaultText(value, fallback);
    }

    public static String defaultText(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    public static <T> T defaultValue(T value, T fallback) {
        return value == null ? fallback : value;
    }

    public static Map<String, Object> castMap(Map<?, ?> value) {
        Map<String, Object> result = new LinkedHashMap<>();
        value.forEach((key, item) -> result.put(String.valueOf(key), item));
        return result;
    }
}
