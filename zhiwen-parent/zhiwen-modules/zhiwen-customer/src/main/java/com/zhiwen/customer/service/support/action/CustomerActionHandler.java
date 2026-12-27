package com.zhiwen.customer.service.support.action;

import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter;

/**
 * 智能体自主操作卡片策略处理器契约 (Agent Action Card Handler Strategy)
 */
public interface CustomerActionHandler {

    /**
     * 判断当前策略是否匹配用户意图
     */
    boolean supports(String content, String lowerContent);

    /**
     * 执行动作并返回包含卡片协议的完整回复内容
     */
    String handle(String content, String lowerContent, Long userId, String userName);

    /**
     * 策略优先级（数值越小优先级越高，按序匹配）
     */
    default int getOrder() {
        return 100;
    }

    /**
     * 声明该处理器对应的语义向量路由意图（开闭原则：新增卡片无需修改工厂映射表）
     */
    default SemanticIntentRouter.UserIntent semanticIntent() {
        return null;
    }
}
