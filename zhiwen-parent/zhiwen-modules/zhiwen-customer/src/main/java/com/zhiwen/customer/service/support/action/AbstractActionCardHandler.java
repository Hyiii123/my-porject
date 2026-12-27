package com.zhiwen.customer.service.support.action;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 动作卡片策略模板方法基类：统一卡片协议序列化、异常处理与关键词匹配助手
 */
public abstract class AbstractActionCardHandler implements CustomerActionHandler {

    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected final ObjectMapper objectMapper;

    protected AbstractActionCardHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    protected String renderCard(String markdownBody, Map<String, Object> cardPayload) {
        try {
            String cardJson = objectMapper.writeValueAsString(cardPayload);
            return markdownBody + "[AGENT_ACTION_CARD:" + cardJson + "]";
        } catch (Exception ex) {
            log.error("生成动作卡片失败 [{}]: {}", cardPayload != null ? cardPayload.get("action") : "unknown", ex.getMessage(), ex);
            return null;
        }
    }

    protected static boolean containsAny(String lower, String... keywords) {
        if (lower == null) {
            return false;
        }
        for (String kw : keywords) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }
}
