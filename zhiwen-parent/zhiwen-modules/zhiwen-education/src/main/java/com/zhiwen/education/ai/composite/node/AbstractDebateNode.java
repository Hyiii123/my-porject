package com.zhiwen.education.ai.composite.node;

import com.zhiwen.education.ai.client.ThirdPartyAiClient;
import com.zhiwen.education.ai.composite.engine.CompositeMultiAgentGraphEngine;
import com.zhiwen.education.ai.composite.model.AgentDebateTurn;
import com.zhiwen.education.ai.composite.model.PlanPatch;
import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 圆桌多智能体辩论节点模板基类（统一 AI 动态立论降级逻辑与黑板发言/耗时记录）
 */
public abstract class AbstractDebateNode {

    protected final Logger log = LoggerFactory.getLogger(getClass());
    protected final ThirdPartyAiClient aiClient;

    protected AbstractDebateNode(ThirdPartyAiClient aiClient) {
        this.aiClient = aiClient;
    }

    protected abstract String speakerCode();

    protected abstract String speakerDisplayName();

    protected String generateArgument(String systemPrompt, String userPrompt, String fallback) {
        if (!CompositeMultiAgentGraphEngine.shouldSkipLlmNarrative()
                && aiClient != null && aiClient.isAvailable()) {
            String dynamic = aiClient.generate(systemPrompt, userPrompt);
            if (dynamic != null && !dynamic.isBlank()) {
                return dynamic.trim();
            }
        }
        return fallback;
    }

    protected void recordDebateTurn(DebateBlackboardState state, int round, String stance, String targetObject,
                                    String argument, String metricSummary, PlanPatch patch,
                                    String latencyKey, long startTimeMs) {
        long latency = System.currentTimeMillis() - startTimeMs;
        if (latencyKey != null) {
            state.recordLatency(latencyKey, latency);
        }
        AgentDebateTurn turn = AgentDebateTurn.builder()
                .round(round)
                .speaker(speakerCode())
                .speakerName(speakerDisplayName())
                .stance(stance)
                .targetObject(targetObject)
                .argument(argument)
                .proposedPatch(patch)
                .metricSummary(metricSummary)
                .latencyMs(latency)
                .timestamp(System.currentTimeMillis())
                .build();
        state.recordTurn(turn);
    }
}
