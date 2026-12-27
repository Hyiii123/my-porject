package com.zhiwen.customer.service.support.action;

import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 智能体自主操作卡片策略调度工厂（基于开闭原则，通过 Handler 自声明 semanticIntent 与 order 动态装配）
 */
@Slf4j
@Component
public class CustomerActionFactory {

    private final List<CustomerActionHandler> handlers;
    private final SemanticIntentRouter semanticRouter;

    public CustomerActionFactory(List<CustomerActionHandler> dynamicHandlers,
                                 @Autowired(required = false) @Qualifier("staticActionCardHandlers") List<CustomerActionHandler> staticHandlers,
                                 @Autowired(required = false) SemanticIntentRouter semanticRouter) {
        List<CustomerActionHandler> combined = new ArrayList<>();
        if (dynamicHandlers != null) {
            combined.addAll(dynamicHandlers);
        }
        if (staticHandlers != null) {
            combined.addAll(staticHandlers);
        }
        this.handlers = combined.stream()
                .distinct()
                .sorted(Comparator.comparingInt(CustomerActionHandler::getOrder))
                .collect(Collectors.toList());
        this.semanticRouter = semanticRouter;
        log.info("【CustomerActionFactory】成功装配全域智能体动作卡片策略处理器，共加载 {} 个策略: {}",
                this.handlers.size(),
                this.handlers.stream().map(h -> h.getClass().getSimpleName() + "(order=" + h.getOrder() + ")").collect(Collectors.toList()));
    }

    public String dispatch(String content, String lowerContent, Long userId, String userName) {
        if (!StringUtils.hasText(content)) {
            return null;
        }

        // 1. 优先采用 BAAI 向量嵌入语义意图路由
        if (semanticRouter != null) {
            SemanticIntentRouter.UserIntent intent = semanticRouter.routeIntent(content);
            if (intent == SemanticIntentRouter.UserIntent.PATH_PLANNING) {
                return null;
            }
            if (intent != null) {
                for (CustomerActionHandler handler : handlers) {
                    if (handler.semanticIntent() == intent) {
                        if (!handler.supports(content, lowerContent)) {
                            log.warn("【语义向量路由】意图命中 [{}] 但对应处理器 [{}] 规则校验未通过，放弃派发并放行",
                                    intent, handler.getClass().getSimpleName());
                            continue;
                        }
                        log.info("【语义向量路由】成功命中动作卡片策略: intent={}, handler={}", intent, handler.getClass().getSimpleName());
                        String result = safeHandle(handler, content, lowerContent, userId, userName);
                        if (StringUtils.hasText(result)) {
                            return result;
                        }
                    }
                }
            }
        }

        // 2. 降级走常规规则责任链匹配
        for (CustomerActionHandler handler : handlers) {
            if (handler.supports(content, lowerContent)) {
                log.debug("命中动作卡片策略: {}", handler.getClass().getSimpleName());
                String result = safeHandle(handler, content, lowerContent, userId, userName);
                if (StringUtils.hasText(result)) {
                    return result;
                }
            }
        }
        return null;
    }

    private String safeHandle(CustomerActionHandler handler, String content, String lowerContent, Long userId, String userName) {
        try {
            return handler.handle(content, lowerContent, userId, userName);
        } catch (Exception ex) {
            log.error("策略处理器 [{}] 执行异常: {}", handler.getClass().getSimpleName(), ex.getMessage(), ex);
            return null;
        }
    }

    public List<CustomerActionHandler> getHandlers() {
        return handlers;
    }
}
