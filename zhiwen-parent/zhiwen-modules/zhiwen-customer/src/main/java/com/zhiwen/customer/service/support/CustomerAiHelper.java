package com.zhiwen.customer.service.support;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.mapper.CustomerAiConfigMapper;
import com.zhiwen.customer.service.CustomerAiClient;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 共享 AI 调用助手与每日配额守卫。
 */
@Slf4j
@Component
public class CustomerAiHelper {

    private final CustomerAiConfigMapper aiConfigMapper;
    private final CustomerAiClient aiClient;
    private final JdbcTemplate jdbcTemplate;

    public CustomerAiHelper(CustomerAiConfigMapper aiConfigMapper, CustomerAiClient aiClient, JdbcTemplate jdbcTemplate) {
        this.aiConfigMapper = aiConfigMapper;
        this.aiClient = aiClient;
        this.jdbcTemplate = jdbcTemplate;
    }

    public String callAi(String systemPrompt, String userPrompt) {
        try {
            CustomerAiConfig cfg = aiConfigMapper.selectOne(new LambdaQueryWrapper<CustomerAiConfig>()
                    .eq(CustomerAiConfig::getEnabled, 1)
                    .last("LIMIT 1"));
            if (cfg == null) {
                cfg = aiConfigMapper.selectOne(new LambdaQueryWrapper<CustomerAiConfig>().last("LIMIT 1"));
            }
            if (cfg == null) {
                return null;
            }
            String reply = aiClient.askRaw(cfg, systemPrompt, userPrompt);
            return StringUtils.hasText(reply) ? reply.trim() : null;
        } catch (Exception e) {
            log.warn("CustomerAiHelper callAi fallback: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 检查并扣减用户今日 AI 配额；管理员 (userId=1) 豁免限制。
     */
    public void checkAndConsumeQuota(Long userId, String quotaKey) {
        if (userId == null || userId == 1L) {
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
        int limit = ((Number) cfg.get("daily_limit")).intValue();
        try {
            Integer vipCnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM zhiwen_trade.tr_user_membership WHERE user_id = ? AND status = 1 AND expire_at > NOW()",
                    Integer.class, userId);
            if (vipCnt != null && vipCnt > 0) {
                limit = ((Number) cfg.get("vip_daily_limit")).intValue();
            }
        } catch (Exception ignored) {
            // 跨库权限受限或尚未开通会员表时沿用默认配额
        }

        LocalDate today = LocalDate.now();
        Integer used = 0;
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT used_count FROM cs_ai_usage_daily WHERE user_id = ? AND quota_key = ? AND usage_date = ?",
                    userId, quotaKey, java.sql.Date.valueOf(today));
            if (!rows.isEmpty()) {
                used = ((Number) rows.get(0).get("used_count")).intValue();
            }
        } catch (Exception ignored) {}

        if (used >= limit) {
            String label = String.valueOf(cfg.get("quota_label"));
            throw new ServiceException("今日「" + label + "」额度已用完（" + used + "/" + limit + "），请明日再试或前往会员中心扩容");
        }

        jdbcTemplate.update(
                "INSERT INTO cs_ai_usage_daily (user_id, quota_key, usage_date, used_count) VALUES (?, ?, ?, 1) "
                        + "ON DUPLICATE KEY UPDATE used_count = used_count + 1",
                userId, quotaKey, java.sql.Date.valueOf(today));
    }

    public List<Map<String, Object>> getQuotaSummary(Long userId) {
        LocalDate today = LocalDate.now();
        boolean isVip = false;
        try {
            Integer vipCnt = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM zhiwen_trade.tr_user_membership WHERE user_id = ? AND status = 1 AND expire_at > NOW()",
                    Integer.class, userId);
            isVip = vipCnt != null && vipCnt > 0;
        } catch (Exception ignored) {}

        List<Map<String, Object>> configs = jdbcTemplate.queryForList(
                "SELECT quota_key, quota_label, daily_limit, vip_daily_limit, enabled FROM cs_ai_quota_config ORDER BY id");
        List<Map<String, Object>> usages = jdbcTemplate.queryForList(
                "SELECT quota_key, used_count FROM cs_ai_usage_daily WHERE user_id = ? AND usage_date = ?",
                userId, java.sql.Date.valueOf(today));
        Map<String, Integer> usedMap = new LinkedHashMap<>();
        for (Map<String, Object> u : usages) {
            usedMap.put(String.valueOf(u.get("quota_key")), ((Number) u.get("used_count")).intValue());
        }
        final boolean vipFlag = isVip;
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
}
