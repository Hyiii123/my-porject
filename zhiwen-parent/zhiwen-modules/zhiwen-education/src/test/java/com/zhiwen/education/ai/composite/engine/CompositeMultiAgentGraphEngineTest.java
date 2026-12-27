package com.zhiwen.education.ai.composite.engine;

import com.zhiwen.education.ai.composite.node.IntentDispatcherNode;
import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import com.zhiwen.education.ai.evals.AgentEvalMetricsVO;
import com.zhiwen.education.ai.evals.AgentEvaluationService;
import com.zhiwen.education.ai.model.*;
import com.zhiwen.education.ai.workflow.AgentWorkflowContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

class CompositeMultiAgentGraphEngineTest {

    private IntentDispatcherNode dispatcherNode;
    private AgentEvaluationService evalService;

    @BeforeEach
    void setUp() {
        dispatcherNode = new IntentDispatcherNode();
        evalService = new AgentEvaluationService();
    }

    @Test
    void testIntentDispatcherRoutesCorrectly() {
        DebateBlackboardState state = DebateBlackboardState.builder()
            .intendedRole("全栈开发工程师")
            .build();

        // 1. 模拟面试意图
        String routeInterview = dispatcherNode.dispatch("我想进行一次Java模拟面试考场", state);
        assertThat(routeInterview).isEqualTo(IntentDispatcherNode.ROUTE_MOCK_INTERVIEW);

        // 2. 事务卡片意图
        String routeCard = dispatcherNode.dispatch("帮我看看购物车有哪些优惠券可以领", state);
        assertThat(routeCard).isEqualTo(IntentDispatcherNode.ROUTE_ACTION_CARD);

        // 3. 规划意图与实体提取
        String routeDebate = dispatcherNode.dispatch("我想转行成为大模型工程师，请为我规划学习路线", state);
        assertThat(routeDebate).isEqualTo(IntentDispatcherNode.ROUTE_MULTI_AGENT_DEBATE);
        assertThat(state.getIntendedRole()).isEqualTo("大语言模型应用工程师");
    }

    @Test
    void testAgentEvaluationMetricsCalculation() {
        // 构造有效工作流上下文
        CriticReport report = CriticReport.builder()
            .passed(true)
            .overallScore(95)
            .prerequisiteScore(100)
            .smoothnessScore(94)
            .balanceScore(92)
            .verdictLevel("卓越 (A+)")
            .build();

        LearningPathPlan plan = LearningPathPlan.builder()
            .intendedRole("Java全栈架构师")
            .totalCourses(4)
            .totalEstimatedHours(100)
            .stages(List.of(
                PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(List.of()).build()
            ))
            .build();

        PersonalizedRecommendVO rec = PersonalizedRecommendVO.builder()
            .id(101L)
            .title("Spring Cloud 微服务架构深度实战")
            .recommendReason("系统化深入掌握 Spring Cloud 微服务治理与高并发架构")
            .skillGapFilled("Spring Cloud 微服务")
            .build();

        AnalyzedCourseVO analyzed = AnalyzedCourseVO.builder()
            .courseId(101L)
            .courseName("Spring Cloud 微服务架构深度实战")
            .coreKnowledgePoints(List.of("Spring Cloud", "Nacos", "微服务"))
            .build();

        UserProfileContext profile = UserProfileContext.builder()
            .skillGaps(List.of("微服务", "Spring Cloud"))
            .build();

        AgentWorkflowContext ctx = AgentWorkflowContext.builder()
            .sessionId(UUID.randomUUID().toString())
            .startTime(System.currentTimeMillis() - 50)
            .userProfile(profile)
            .learningPathPlan(plan)
            .criticReport(report)
            .passedCritic(true)
            .recommendations(List.of(rec))
            .analyzedCourses(List.of(analyzed))
            .agentLatencies(Map.of("IndustryArchitectNode", 15L, "PathCriticNode", 10L))
            .build();

        evalService.recordPipelineExecution(ctx);

        AgentEvalMetricsVO metrics = evalService.getMetricsSnapshot();
        assertThat(metrics.getTotalPipelinesRun()).isEqualTo(1L);
        assertThat(metrics.getDagValidityRate()).isEqualTo(100.0);
        assertThat(metrics.getFaithfulnessScore()).isGreaterThanOrEqualTo(90.0);
        assertThat(metrics.getIntentAlignmentScore()).isGreaterThanOrEqualTo(90.0);
        assertThat(metrics.getRemedySuccessRate()).isEqualTo(100.0);
        assertThat(metrics.getDisagreementConvergenceRate()).isGreaterThanOrEqualTo(80.0);
        assertThat(metrics.getOverallHealthGrade()).contains("AAA");
    }

    @Test
    void testBlackboardApplyPatchRemovesInsertsAndDeduplicates() {
        AnalyzedCourseVO c1 = AnalyzedCourseVO.builder().courseId(1L).courseName("Java 基础").difficultyLevel(1).build();
        AnalyzedCourseVO c2 = AnalyzedCourseVO.builder().courseId(2L).courseName("高难内核调优").difficultyLevel(3).build();
        AnalyzedCourseVO c3 = AnalyzedCourseVO.builder().courseId(3L).courseName("SpringBoot 过渡实战").difficultyLevel(2).build();

        PathStageVO s1 = PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(new ArrayList<>(List.of(c1))).estimatedHours(24).build();
        PathStageVO s2 = PathStageVO.builder().stageIndex(2).stageName("阶段二").courses(new ArrayList<>(List.of(c2))).estimatedHours(48).build();

        DebateBlackboardState state = DebateBlackboardState.builder()
            .intendedRole("Java全栈架构师")
            .currentDraftPlan(LearningPathPlan.builder()
                .intendedRole("Java全栈架构师").totalCourses(2).totalEstimatedHours(72)
                .stages(new ArrayList<>(List.of(s1, s2))).build())
            .build();

        com.zhiwen.education.ai.composite.model.PlanPatch patch = com.zhiwen.education.ai.composite.model.PlanPatch.builder()
            .targetStageIndex(2)
            .removeCourseIds(List.of(2L))
            .insertCourses(List.of(c1, c3)) // c1 已在阶段一，应自动全局去重不重复插入
            .hoursAdjustment(-12)
            .rationale("压减阶段二超载学时并平滑过渡")
            .build();

        state.applyPatch(patch);

        assertThat(s2.getCourses()).extracting(AnalyzedCourseVO::getCourseId).containsExactly(3L);
        assertThat(s2.getEstimatedHours()).isEqualTo(36);
        assertThat(state.getCurrentDraftPlan().getTotalCourses()).isEqualTo(2);
        assertThat(state.getCurrentDraftPlan().getTotalEstimatedHours()).isEqualTo(60);
    }

    @Test
    void testBlackboardRecordTurnTriggersPatchAndLatency() {
        AnalyzedCourseVO c1 = AnalyzedCourseVO.builder().courseId(10L).courseName("MySQL 实战").difficultyLevel(1).build();
        PathStageVO s1 = PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(new ArrayList<>()).estimatedHours(20).build();
        DebateBlackboardState state = DebateBlackboardState.builder()
            .intendedRole("Java后端")
            .currentDraftPlan(LearningPathPlan.builder().stages(new ArrayList<>(List.of(s1))).build())
            .build();

        com.zhiwen.education.ai.composite.model.AgentDebateTurn turn = com.zhiwen.education.ai.composite.model.AgentDebateTurn.builder()
            .round(2)
            .speaker("IndustryArchitect")
            .stance("COMPROMISE")
            .proposedPatch(com.zhiwen.education.ai.composite.model.PlanPatch.builder()
                .targetStageIndex(1).insertCourses(List.of(c1)).hoursAdjustment(-20).build())
            .build();

        state.recordTurn(turn);
        state.recordLatency("IndustryArchitectNode", 42L);

        assertThat(state.getDialogueTurns()).hasSize(1);
        assertThat(s1.getCourses()).extracting(AnalyzedCourseVO::getCourseId).containsExactly(10L);
        assertThat(s1.getEstimatedHours()).isEqualTo(15); // 下限保护 >= 15h
        assertThat(state.getNodeLatencies()).containsEntry("IndustryArchitectNode", 42L);
    }

    @Test
    void testIntentDispatcherFallbackToDebateOnBlankOrAmbiguousQuery() {
        DebateBlackboardState st1 = DebateBlackboardState.builder().intendedRole("Java后端").build();
        assertThat(dispatcherNode.dispatch("", st1)).isEqualTo(IntentDispatcherNode.ROUTE_MULTI_AGENT_DEBATE);

        DebateBlackboardState st2 = DebateBlackboardState.builder().intendedRole("Java后端").build();
        assertThat(dispatcherNode.dispatch("请结合我的情况给出建议", st2)).isEqualTo(IntentDispatcherNode.ROUTE_MULTI_AGENT_DEBATE);
    }

    @Test
    void testEbbinghausMemoryEpisodeDecayAndUrgencyAlert() {
        long now = System.currentTimeMillis();
        com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode fresh =
            new com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode(now - 60_000L, "Java后端", "分布式事务", "加强实战", 85);
        assertThat(fresh.getRetentionRate()).isGreaterThan(0.90);
        assertThat(fresh.isReviewUrgent()).isFalse();

        long sevenDaysAgo = now - 7L * 24L * 3600L * 1000L;
        com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode stale =
            new com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode(sevenDaysAgo, "Java后端", "JVM垃圾回收调优", "前置复习", 65);
        assertThat(stale.getRetentionRate()).isLessThan(0.58);
        assertThat(stale.isReviewUrgent()).isTrue();
        assertThat(stale.getUrgencyScore()).isGreaterThan(fresh.getUrgencyScore());
    }

    @Test
    void testAgentMemoryServiceRetrieveContextUrgentAndHealthy() {
        com.zhiwen.common.redis.service.RedisService redisMock = org.mockito.Mockito.mock(com.zhiwen.common.redis.service.RedisService.class);
        com.zhiwen.education.ai.memory.AgentMemoryService memoryService = new com.zhiwen.education.ai.memory.AgentMemoryService(redisMock);

        long oldTs = System.currentTimeMillis() - 10L * 24L * 3600L * 1000L;
        com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode urgentEp =
            new com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode(oldTs, "Java后端", "并发锁原理", "先修补齐", 60);

        org.mockito.Mockito.when(redisMock.getCacheList("edu:ai:memory:user:888"))
            .thenReturn(new ArrayList<>(List.of(urgentEp)));

        String ctxUrgent = memoryService.retrieveEpisodicContext(888L, "Java后端");
        assertThat(ctxUrgent).contains("艾宾浩斯遗忘临界预警").contains("并发锁原理");

        long freshTs = System.currentTimeMillis() - 3600_000L;
        com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode healthyEp =
            new com.zhiwen.education.ai.memory.AgentMemoryService.MemoryEpisode(freshTs, "Java后端", "Redis缓存穿透", "继续进阶", 92);
        org.mockito.Mockito.when(redisMock.getCacheList("edu:ai:memory:user:889"))
            .thenReturn(new ArrayList<>(List.of(healthyEp)));

        String ctxHealthy = memoryService.retrieveEpisodicContext(889L, "Java后端");
        assertThat(ctxHealthy).contains("记忆留存良好").contains("Redis缓存穿透");
    }

    @Test
    void testAgentEvaluationRecordsUnpassedCriticAndLowersDagValidity() {
        CriticReport failReport = CriticReport.builder()
            .passed(false).overallScore(62).prerequisiteScore(55).smoothnessScore(65).balanceScore(70)
            .topologyValid(false).verdictLevel("待优化 (C)").build();

        AgentWorkflowContext ctx = AgentWorkflowContext.builder()
            .sessionId(UUID.randomUUID().toString())
            .startTime(System.currentTimeMillis() - 30)
            .userProfile(UserProfileContext.builder().skillGaps(List.of("Kafka")).build())
            .learningPathPlan(LearningPathPlan.builder().intendedRole("Java后端")
                .stages(List.of(PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(List.of()).build()))
                .build())
            .criticReport(failReport)
            .passedCritic(false)
            .recommendations(List.of(PersonalizedRecommendVO.builder()
                .id(201L).title("虚构不存在的量子课程").recommendReason("完全无关虚构内容").build()))
            .analyzedCourses(List.of(AnalyzedCourseVO.builder()
                .courseId(201L).courseName("MySQL入门").coreKnowledgePoints(List.of("MySQL", "索引")).build()))
            .build();

        evalService.recordPipelineExecution(ctx);
        AgentEvalMetricsVO metrics = evalService.getMetricsSnapshot();
        assertThat(metrics.getTotalPipelinesRun()).isEqualTo(1L);
        assertThat(metrics.getDagValidityRate()).isEqualTo(55.0);
        assertThat(metrics.getRemedySuccessRate()).isEqualTo(0.0);
        assertThat(metrics.getFaithfulnessScore()).isEqualTo(0.0);
        assertThat(metrics.getOverallHealthGrade()).doesNotContain("AAA");
    }
}
