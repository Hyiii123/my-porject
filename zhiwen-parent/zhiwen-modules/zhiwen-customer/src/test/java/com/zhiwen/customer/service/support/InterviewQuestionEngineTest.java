package com.zhiwen.customer.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.domain.CustomerKnowledge;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.mapper.CustomerAiConfigMapper;
import com.zhiwen.customer.mapper.CustomerKnowledgeMapper;
import com.zhiwen.customer.service.CustomerAiClient;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 模拟面试出题引擎单元测试：验证 Top-K 加权随机、跨历史场次去重、单场类目全覆盖与终局算法多题池/AI 定制。
 */
class InterviewQuestionEngineTest {

    private CustomerKnowledgeMapper knowledgeMapper;
    private CustomerAiConfigMapper aiConfigMapper;
    private CustomerAiClient aiClient;
    private CustomerAiProperties aiProperties;
    private InterviewQuestionEngine engine;

    @BeforeEach
    void setUp() {
        knowledgeMapper = mock(CustomerKnowledgeMapper.class);
        aiConfigMapper = mock(CustomerAiConfigMapper.class);
        aiClient = mock(CustomerAiClient.class);
        aiProperties = new CustomerAiProperties();
        engine = new InterviewQuestionEngine(
                knowledgeMapper, aiConfigMapper, aiClient, aiProperties, new ObjectMapper());
    }

    @Test
    void shouldCoverAllTenDistinctCategoriesWithinOneSessionAndVaryAcrossSessions() {
        List<String> sessionA = new ArrayList<>();
        List<String> sessionB = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            sessionA.add(engine.resolveXiaolinCategory(10001L, InterviewQuestionEngine.JobTrack.BACKEND_JAVA, i, "Java Spring MySQL Redis"));
            sessionB.add(engine.resolveXiaolinCategory(20099L, InterviewQuestionEngine.JobTrack.BACKEND_JAVA, i, "Java Spring MySQL Redis"));
        }

        assertThat(new HashSet<>(sessionA)).hasSize(10);
        assertThat(new HashSet<>(sessionB)).hasSize(10);
        assertThat(sessionA).isNotEqualTo(sessionB);
    }

    @Test
    void shouldExcludeRecentHistoryAndPerformTopKWeightedRandomSelection() {
        List<CustomerKnowledge> pool = new ArrayList<>();
        for (long i = 1; i <= 12; i++) {
            CustomerKnowledge k = new CustomerKnowledge();
            k.setId(i);
            k.setCategory("Redis与高性能缓存");
            k.setQuestion("Redis缓存第" + i + "题底层原理与高并发机制剖析？");
            k.setKeywords("redis,缓存");
            k.setAnswer("标准答案" + i);
            pool.add(k);
        }
        // 低相关性噪声题（不应挤进 Top-K）
        for (long i = 101; i <= 106; i++) {
            CustomerKnowledge low = new CustomerKnowledge();
            low.setId(i);
            low.setCategory("Redis与高性能缓存");
            low.setQuestion("无关的基础概念介绍这是一段超长并且不包含任何简历技术栈关键词的普通描述文本" + i);
            low.setKeywords("other");
            low.setAnswer("普通答案");
            pool.add(low);
        }

        // 假设 ID 1、2 和带阶段前缀的第 3 题已在历史场次考过
        Set<Long> historyIds = Set.of(1L, 2L);
        Set<String> historyQuestions = Set.of(
                InterviewQuestionEngine.normalizeQuestionForDedup(
                        "很好，对你的背景有了初步了解。接下来我们进入第二环节【核心基础八股与底层技术考查】。首先深入聊聊：Redis缓存第3题底层原理与高并发机制剖析？"));

        Set<Long> pickedIds = new HashSet<>();
        for (int trial = 0; trial < 40; trial++) {
            CustomerKnowledge chosen = engine.filterXiaolinQuestionByResume(
                    pool, "核心技能=Redis、缓存、高并发", 88, Set.of(), historyIds, historyQuestions);
            assertThat(chosen).isNotNull();
            assertThat(chosen.getId()).isNotIn(1L, 2L, 3L);
            assertThat(chosen.getId()).isBetween(4L, 12L);
            pickedIds.add(chosen.getId());
        }

        // 验证随机性：40 次抽取必须覆盖多道不同高分题，不再锁死在同一条
        assertThat(pickedIds.size()).isGreaterThanOrEqualTo(4);
    }

    @Test
    void shouldGracefullyFallbackToHistoryWhenAllCategoryQuestionsExhausted() {
        CustomerKnowledge onlyOne = new CustomerKnowledge();
        onlyOne.setId(99L);
        onlyOne.setQuestion("Redis持久化RDB与AOF底层原理？");
        onlyOne.setKeywords("redis");

        CustomerKnowledge chosen = engine.filterXiaolinQuestionByResume(
                List.of(onlyOne), "Redis", 80, Set.of(), Set.of(99L), Set.of());

        assertThat(chosen).isNotNull();
        assertThat(chosen.getId()).isEqualTo(99L);
    }

    @Test
    void shouldDrawNonRepeatingCodingProblemsFromExpandedPoolAcrossConsecutiveSessions() {
        when(aiClient.askRaw(any(CustomerAiConfig.class), anyString(), anyString())).thenReturn(null);

        for (InterviewQuestionEngine.JobTrack track : InterviewQuestionEngine.JobTrack.values()) {
            assertThat(engine.resolveCodingProblemPool(track)).hasSize(4);
        }

        InterviewSession session = new InterviewSession();
        session.setId(5001L);
        session.setTargetJob("Java高级开发工程师");
        session.setInterviewerStyle("p7_architect");

        Set<String> seen = new HashSet<>();
        for (int round = 0; round < 4; round++) {
            session.setId(5001L + round);
            InterviewQuestionEngine.CodingProblemResult res = engine.generateCodingProblem(
                    session, InterviewQuestionEngine.JobTrack.BACKEND_JAVA, seen);
            assertThat(res).isNotNull();
            assertThat(res.question()).isNotBlank();
            assertThat(res.standardReference()).isNotBlank();
            String norm = InterviewQuestionEngine.normalizeQuestionForDedup(res.question());
            assertThat(seen).doesNotContain(norm);
            seen.add(norm);
        }
        assertThat(seen).hasSize(4);
    }

    @Test
    void shouldPreferAiTailoredCodingProblemWhenAvailableAndNotDuplicate() {
        when(aiClient.askRaw(any(CustomerAiConfig.class), anyString(), anyString())).thenReturn(
                "{\"question\":\"【代码实战题】：请在右侧代码沙箱中实现一个『带分片锁的本地热点探测计数器』，要求高并发无阻塞并分析复杂度。\","
                        + "\"standardReference\":\"【标杆示范满分答案 (分段热点计数器)】\\n```java\\nclass HotCounter {}\\n```\\n【复杂度分析】：O(1)\"}");

        InterviewSession session = new InterviewSession();
        session.setId(9001L);
        session.setTargetJob("Java高级开发工程师");
        session.setResumeSummary("核心技能=Java, Redis, RocketMQ; 重点项目=智问学伴高并发平台");

        InterviewQuestionEngine.CodingProblemResult res = engine.generateCodingProblem(
                session, InterviewQuestionEngine.JobTrack.BACKEND_JAVA, Set.of("【代码实战题】：旧题"));

        assertThat(res.question()).contains("带分片锁的本地热点探测计数器");
        assertThat(res.standardReference()).contains("分段热点计数器");
    }

    @Test
    void shouldUseDirectScenarioGuidelinesWhenResumeIsAbsent() {
        String noResumeRules = engine.buildProjectDrillRules(false, "Java高级开发工程师");
        String withResumeRules = engine.buildProjectDrillRules(true, "Java高级开发工程师");

        assertThat(noResumeRules).contains("严禁向候选人索要简历").contains("Java高级开发工程师");
        assertThat(withResumeRules).contains("必须基于简历");
    }

    @Test
    void shouldCombineEvaluationAndNextProjectDrillInSingleAiCall() {
        InterviewEvaluator evaluator = new InterviewEvaluator(
                aiConfigMapper, aiClient, aiProperties, new ObjectMapper(), engine);
        when(aiClient.askRaw(any(CustomerAiConfig.class), anyString(), anyString())).thenReturn(
                "{\"score\":88,\"feedback\":\"【亮点】：缓存一致性思路清晰\",\"standardRef\":\"参考思路\","
                        + "\"nextDimension\":\"高并发限流与熔断\",\"nextQuestion\":\"热点商品秒杀时如何设计多级限流？\","
                        + "\"nextStandardReference\":\"【标杆示范】1. 网关限流 2. 本地令牌桶\"}");

        InterviewSession session = new InterviewSession();
        session.setId(8801L);
        session.setTargetJob("Java高级开发工程师");
        session.setCompanyTarget("大厂通用");
        session.setInterviewerStyle("p7_architect");

        com.zhiwen.customer.domain.interview.InterviewTurn turn = new com.zhiwen.customer.domain.interview.InterviewTurn();
        turn.setTurnNum(2);
        turn.setDimension("【环节二·Redis】");
        turn.setQuestion("缓存穿透如何解决？");
        turn.setUserAnswer("使用布隆过滤器拦截非法Key并缓存空值。");

        InterviewEvaluator.CombinedEvalAndDrill combined = evaluator.evaluateAndGenerateNextProjectDrill(
                session, turn, "布隆过滤器+空值缓存", 1, Set.of());

        assertThat(combined).isNotNull();
        assertThat(combined.evaluation().score()).isEqualTo(88);
        assertThat(combined.evaluation().feedback()).contains("缓存一致性");
        assertThat(combined.nextDrill()).isNotNull();
        assertThat(combined.nextDrill().question()).contains("热点商品秒杀时如何设计多级限流");
    }

    @Test
    void shouldProxyTaffyChatThroughBackendAiAndParseMoodTag() {
        InterviewEvaluator evaluator = new InterviewEvaluator(
                aiConfigMapper, aiClient, aiProperties, new ObjectMapper(), engine);
        when(aiClient.askRaw(any(CustomerAiConfig.class), anyString(), anyString()))
                .thenReturn("[CHEER] 答得很棒喵~ 记得补充一下分布式锁续期看门狗细节哦！");

        com.zhiwen.customer.domain.interview.dto.TaffyChatRequest req =
                new com.zhiwen.customer.domain.interview.dto.TaffyChatRequest();
        req.setMessage("我刚才这道题答得怎么样？");
        req.setCurrentQuestion("Redis分布式锁如何实现？");

        java.util.Map<String, Object> resp = evaluator.chatWithTaffy(req);
        assertThat(resp.get("source")).isEqualTo("ai");
        assertThat(resp.get("mood")).isEqualTo("cheer");
        assertThat(String.valueOf(resp.get("reply"))).doesNotContain("[CHEER]").contains("看门狗");
    }
}
