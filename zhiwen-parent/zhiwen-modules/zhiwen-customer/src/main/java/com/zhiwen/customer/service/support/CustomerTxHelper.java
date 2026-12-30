package com.zhiwen.customer.service.support;

import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客服与面试领域细粒度事务辅助器：
 * 将短耗时数据库落库与长耗时外部 HTTP（RapidOCR / LLM / Whisper）严格解耦，
 * 同时保持位于 com.zhiwen.customer.* 包内以兼容 2C2G 单体版 MonolithDomainRoutingConfig 自动路由至 customerTransactionManager。
 */
@Component
public class CustomerTxHelper {

    @Transactional(rollbackFor = Exception.class)
    public <T> T runInTx(Supplier<T> action) {
        return action.get();
    }

    @Transactional(rollbackFor = Exception.class)
    public void runInTxVoid(Runnable action) {
        action.run();
    }
}
