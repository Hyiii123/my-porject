package com.zhiwen.customer.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.mapper.CustomerAiConfigMapper;
import com.zhiwen.customer.service.CustomerAiClient;
import java.sql.Date;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 共享 AI 配置解析、统一调用助手、JSON 剥离与每日配额守卫。
 */
@Slf4j
@Component
public class CustomerAiHelper {

    public static final long DEFAULT_CONFIG_ID = 1L;
    public static final String DEFAULT_INTERVIEWER_SYSTEM_PROMPT = "你是一位顶尖大厂技术专家兼资深面试官。";

    private final CustomerAiConfigMapper aiConfigMapper;
    private final CustomerAiClient aiClient;
    private final CustomerAiProperties aiProperties;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public CustomerAiHelper(CustomerAiConfigMapper aiConfigMapper,
                            CustomerAiClient aiClient,
                            CustomerAiProperties aiProperties,
                            @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.aiConfigMapper = aiConfigMapper;
        this.aiClient = aiClient;
        this.aiProperties = aiProperties;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 兼容单元测试无 JdbcTemplate 场景的便捷重载 */
    public CustomerAiHelper(CustomerAiConfigMapper aiConfigMapper,
                            CustomerAiClient aiClient,
                            CustomerAiProperties aiProperties) {
        this(aiConfigMapper, aiClient, aiProperties, null);
    }

    public CustomerAiConfig effectiveAiConfig() {
        return effectiveAiConfig(true, false);
    }

    public CustomerAiConfig effectiveAiConfig(boolean defaultEnabled, boolean includeSystemPrompt) {
        CustomerAiConfig config = aiConfigMapper.selectOne(
                new LambdaQueryWrapper<CustomerAiConfig>()
                        .eq(CustomerAiConfig::getEnabled, 1)
                        .orderByDesc(CustomerAiConfig::getUpdateTime)
                        .last("LIMIT 1")
        );
        if (config == null) {
            config = aiConfigMapper.selectOne(
                    new LambdaQueryWrapper<CustomerAiConfig>()
                            .orderByDesc(CustomerAiConfig::getUpdateTime)
                            .last("LIMIT 1")
            );
        }
        if (config != null) {
            return config;
        }
        if (aiProperties == null) {
            return null;
        }
        CustomerAiConfig value = new CustomerAiConfig();
        value.setId(DEFAULT_CONFIG_ID);
        value.setProvider("pixel");
        value.setBaseUrl(aiProperties.getBaseUrl());
        value.setEndpointPath(aiProperties.getEndpointPath());
        value.setModel(aiProperties.getModel());
        value.setEnabled(defaultEnabled ? 1 : 0);
        value.setTimeoutMs(aiProperties.getTimeoutMs());
        value.setMaxRetries(aiProperties.getMaxRetries());
        if (includeSystemPrompt) {
            value.setSystemPrompt(aiProperties.getSystemPrompt());
        }
        return value;
    }

    public String callAi(String systemPrompt, String userPrompt) {
        return callAiWithFallback(systemPrompt, userPrompt, null);
    }

    public String callInterviewerAi(String prompt, String fallback) {
        return callAiWithFallback(DEFAULT_INTERVIEWER_SYSTEM_PROMPT, prompt, fallback);
    }

    public String callAiWithFallback(String systemPrompt, String userPrompt, String fallback) {
        try {
            CustomerAiConfig cfg = effectiveAiConfig();
            if (cfg == null) {
                return fallback;
            }
            String reply = aiClient.askRaw(cfg, systemPrompt, userPrompt);
            if (StringUtils.hasText(reply)) {
                return reply.trim();
            }
        } catch (Exception e) {
            log.warn("CustomerAiHelper callAi fallback: {}", e.getMessage());
        }
        return fallback;
    }

    public static String extractJson(String text) {
        if (!StringUtils.hasText(text)) {
            return "{}";
        }
        String s = text.trim();
        if (s.startsWith("```")) {
            int firstLine = s.indexOf('\n');
            if (firstLine != -1) {
                s = s.substring(firstLine + 1);
            }
            int lastFence = s.lastIndexOf("```");
            if (lastFence != -1) {
                s = s.substring(0, lastFence);
            }
            s = s.trim();
        }
        int start = s.indexOf('{');
        int end = s.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return s.substring(start, end + 1);
        }
        return s.trim();
    }

    @org.springframework.beans.factory.annotation.Value("${zhiwen.db.trade:zhiwen_trade}")
    private String tradeSchema;

    private static String safeSchema(String s, String fallback) {
        return (s != null && s.matches("[A-Za-z0-9_]+")) ? s : fallback;
    }

    /**
     * 检查并扣减用户今日 AI 配额（原子 INSERT IGNORE + 条件 UPDATE，彻底消除并发超扣与异常 fail-open）；管理员角色豁免限制。
     */
    public void checkAndConsumeQuota(Long userId, String quotaKey) {
        if (userId == null || com.zhiwen.common.security.utils.SecurityUtils.isAdmin(userId) || jdbcTemplate == null) {
            return;
        }
        List<Map<String, Object>> cfgRows = jdbcTemplate.queryForList(
                "SELECT daily_limit, vip_daily_limit, enabled, quota_label FROM cs_ai_quota_config WHERE quota_key = ? LIMIT 1",
                quotaKey);
        if (cfgRows.isEmpty()) {
            return;
        }
        Map<String, Object> cfg = cfgRows.get(0);
        if (((Number) cfg.get("enabled")).intValue() != 1) {
            return;
        }
        int limit = isActiveVip(userId)
                ? ((Number) cfg.get("vip_daily_limit")).intValue()
                : ((Number) cfg.get("daily_limit")).intValue();

        LocalDate today = LocalDate.now();
        jdbcTemplate.update(
                "INSERT IGNORE INTO cs_ai_usage_daily (user_id, quota_key, usage_date, used_count) VALUES (?, ?, ?, 0)",
                userId, quotaKey, Date.valueOf(today));
        int affected = jdbcTemplate.update(
                "UPDATE cs_ai_usage_daily SET used_count = used_count + 1 "
                        + "WHERE user_id = ? AND quota_key = ? AND usage_date = ? AND used_count < ?",
                userId, quotaKey, Date.valueOf(today), limit);
        if (affected == 0) {
            String label = String.valueOf(cfg.get("quota_label"));
            throw new ServiceException("今日「" + label + "」额度已用完（上限 " + limit + " 次），请明日再试或前往会员中心扩容");
        }
    }

    public List<Map<String, Object>> getQuotaSummary(Long userId) {
        if (jdbcTemplate == null) {
            return List.of();
        }
        LocalDate today = LocalDate.now();
        boolean vipFlag = isActiveVip(userId);

        List<Map<String, Object>> configs = jdbcTemplate.queryForList(
                "SELECT quota_key, quota_label, daily_limit, vip_daily_limit, enabled FROM cs_ai_quota_config ORDER BY id");
        List<Map<String, Object>> usages = jdbcTemplate.queryForList(
                "SELECT quota_key, used_count FROM cs_ai_usage_daily WHERE user_id = ? AND usage_date = ?",
                userId, Date.valueOf(today));
        Map<String, Integer> usedMap = new LinkedHashMap<>();
        for (Map<String, Object> u : usages) {
            usedMap.put(String.valueOf(u.get("quota_key")), ((Number) u.get("used_count")).intValue());
        }
        return configs.stream().map(c -> {
            String key = String.valueOf(c.get("quota_key"));
            int limit = vipFlag ? ((Number) c.get("vip_daily_limit")).intValue() : ((Number) c.get("daily_limit")).intValue();
            int used = usedMap.getOrDefault(key, 0);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("quotaKey", key);
            item.put("quotaLabel", c.get("quota_label"));
            item.put("used", used);
            item.put("limit", limit);
            item.put("remaining", Math.max(0, limit - used));
            item.put("isVip", vipFlag);
            item.put("enabled", ((Number) c.get("enabled")).intValue() == 1);
            return item;
        }).toList();
    }

    private boolean isActiveVip(Long userId) {
        if (userId == null || jdbcTemplate == null) {
            return false;
        }
        try {
            String tradeDb = safeSchema(tradeSchema, "zhiwen_trade");
            Integer vipCnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM " + tradeDb + ".tr_user_membership WHERE user_id = ? AND status = 1 AND plan_code <> 'free' AND expire_at > NOW()",
                    Integer.class, userId);
            return vipCnt != null && vipCnt > 0;
        } catch (Exception ignored) {
            return false;
        }
    }
}
