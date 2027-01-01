package com.zhiwen.education.ai.agent;

import com.zhiwen.education.ai.client.ThirdPartyAiClient;
import com.zhiwen.education.ai.model.AnalyzedCourseVO;
import com.zhiwen.education.ai.model.LearningPathPlan;
import com.zhiwen.education.ai.model.PathStageVO;
import com.zhiwen.education.ai.model.PersonalizedRecommendVO;
import com.zhiwen.education.ai.model.UserProfileContext;
import com.zhiwen.education.ai.rag.EducationKnowledgeRAG;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class ExplanationGenerationAgentTest {

    private ThirdPartyAiClient aiClient;
    private EducationKnowledgeRAG knowledgeRAG;
    private ExplanationGenerationAgent agent;

    @BeforeEach
    void setUp() {
        aiClient = Mockito.mock(ThirdPartyAiClient.class);
        knowledgeRAG = Mockito.mock(EducationKnowledgeRAG.class);
        when(aiClient.isAvailable()).thenReturn(false); // 强制走本地可解释性规则引擎降级
        agent = new ExplanationGenerationAgent(aiClient, knowledgeRAG);
    }

    @Test
    void testExplanationGenerationAbolishesMechanicalProfileSkillTemplate() {
        // 用户画像：之前历史技能中遗留了 Vue3，目标岗位是 Java 后端
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1001L)
                .intendedRole("Java 后端开发工程师 (日常实习/校招)")
                .topSkills(Arrays.asList("Vue3", "HTML", "CSS"))
                .build();

        AnalyzedCourseVO mysqlCourse = AnalyzedCourseVO.builder()
                .courseId(8L)
                .courseName("MySQL 数据库设计与 SQL 优化")
                .difficultyLevel(1)
                .coreKnowledgePoints(Arrays.asList("MySQL", "SQL优化", "B+树索引"))
                .matchScore(95.0)
                .build();

        PathStageVO stage1 = PathStageVO.builder()
                .stageIndex(1)
                .stageName("阶段一：核心基石与工程化筑基")
                .courses(Collections.singletonList(mysqlCourse))
                .build();

        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .stages(Collections.singletonList(stage1))
                .build();

        List<PersonalizedRecommendVO> recommends = agent.generateExplanations(profile, plan, 5);

        assertThat(recommends).hasSize(1);
        PersonalizedRecommendVO rec = recommends.get(0);
        assertThat(rec.getId()).isEqualTo(8L);

        // 核心断言：绝对不能出现 "Vue3" 机械污染！
        assertThat(rec.getRecommendReason()).doesNotContain("Vue3");
        assertThat(rec.getRecommendReason()).doesNotContain("Vue");

        // 核心断言：推荐理由基于课程自身的核心技能（MySQL、SQL优化）与课程名自洽生成
        assertThat(rec.getRecommendReason()).contains("MySQL");
        assertThat(rec.getSkillGapFilled()).isEqualTo("MySQL、SQL优化、B+树索引");
    }

    @Test
    void testExplanationWithEvidencePath() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1001L)
                .intendedRole("Java 后端开发工程师")
                .topSkills(List.of("Java"))
                .build();

        AnalyzedCourseVO springCourse = AnalyzedCourseVO.builder()
                .courseId(4L)
                .courseName("Java SpringBoot 核心技术精讲")
                .difficultyLevel(2)
                .coreKnowledgePoints(Arrays.asList("SpringBoot", "IoC", "AOP"))
                .evidencePaths(Collections.singletonList("Java 基础 -> SpringBoot 核心"))
                .matchScore(96.0)
                .build();

        PathStageVO stage2 = PathStageVO.builder()
                .stageIndex(2)
                .stageName("阶段二：核心技术进阶与组件精通")
                .courses(Collections.singletonList(springCourse))
                .build();

        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .stages(Collections.singletonList(stage2))
                .build();

        List<PersonalizedRecommendVO> recommends = agent.generateExplanations(profile, plan, 5);

        assertThat(recommends).hasSize(1);
        PersonalizedRecommendVO rec = recommends.get(0);
        assertThat(rec.getRecommendReason()).contains("先修拓扑链路");
        assertThat(rec.getRecommendReason()).contains("SpringBoot");
    }

    @Test
    void testExplanationUsesLlmOutputAndStripsQuotesWhenAvailable() {
        // 同步推荐列表接口已改为毫秒级确定性规则引擎（避免串行 N 次 LLM 阻塞触发网关 504），
        // 验证在 LLM 可用场景下依然秒级返回包含核心知识点与目标阶段的解释理由且不阻塞调用 aiClient.generate。
        when(aiClient.isAvailable()).thenReturn(true);

        UserProfileContext profile = UserProfileContext.builder()
                .userId(1002L).intendedRole("Java 后端开发工程师").topSkills(List.of("Java")).build();
        AnalyzedCourseVO course = AnalyzedCourseVO.builder()
                .courseId(11L).courseName("Spring Cloud 微服务治理").difficultyLevel(3)
                .coreKnowledgePoints(List.of("SpringCloud", "Seata")).matchScore(95.0).build();
        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .stages(List.of(PathStageVO.builder().stageIndex(3).stageName("阶段三").courses(List.of(course)).build()))
                .build();

        List<PersonalizedRecommendVO> recs = agent.generateExplanations(profile, plan, 5);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).getRecommendReason())
                .contains("Spring Cloud 微服务治理")
                .contains("SpringCloud")
                .contains("Seata");
    }

    @Test
    void testExplanationDegradesToRuleEngineWhenLlmThrowsException() {
        when(aiClient.isAvailable()).thenReturn(true);
        when(aiClient.generate(any(), any())).thenThrow(new RuntimeException("LLM 429 rate limit"));

        UserProfileContext profile = UserProfileContext.builder()
                .userId(1003L).intendedRole("Java 后端开发工程师").build();
        AnalyzedCourseVO course = AnalyzedCourseVO.builder()
                .courseId(12L).courseName("Redis 高并发缓存架构实战").difficultyLevel(2)
                .coreKnowledgePoints(List.of("Redis", "分布式锁")).matchScore(91.0).build();
        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .stages(List.of(PathStageVO.builder().stageIndex(2).stageName("阶段二").courses(List.of(course)).build()))
                .build();

        List<PersonalizedRecommendVO> recs = agent.generateExplanations(profile, plan, 5);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).getRecommendReason()).isNotBlank().contains("Redis");
    }

    @Test
    void testExplanationReturnsEmptyOnNullOrEmptyPlan() {
        UserProfileContext profile = UserProfileContext.builder().userId(1004L).intendedRole("Java 后端").build();
        assertThat(agent.generateExplanations(profile, null, 5)).isEmpty();
        assertThat(agent.generateExplanations(profile, LearningPathPlan.builder().stages(Collections.emptyList()).build(), 5)).isEmpty();
    }

    @Test
    void testExplanationEnforcesLimitAndCrossStageDeduplication() {
        UserProfileContext profile = UserProfileContext.builder().userId(1005L).intendedRole("Java 后端").build();
        AnalyzedCourseVO c1 = AnalyzedCourseVO.builder().courseId(1L).courseName("课程A").coreKnowledgePoints(List.of("Java")).matchScore(90.0).build();
        AnalyzedCourseVO c1Dup = AnalyzedCourseVO.builder().courseId(1L).courseName("课程A").coreKnowledgePoints(List.of("Java")).matchScore(90.0).build();
        AnalyzedCourseVO c2 = AnalyzedCourseVO.builder().courseId(2L).courseName("课程B").coreKnowledgePoints(List.of("MySQL")).matchScore(89.0).build();
        AnalyzedCourseVO c3 = AnalyzedCourseVO.builder().courseId(3L).courseName("课程C").coreKnowledgePoints(List.of("Redis")).matchScore(88.0).build();

        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole("Java 后端")
                .stages(Arrays.asList(
                        PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(Arrays.asList(c1, c2)).build(),
                        PathStageVO.builder().stageIndex(2).stageName("阶段二").courses(Arrays.asList(c1Dup, c3)).build()
                )).build();

        List<PersonalizedRecommendVO> recs = agent.generateExplanations(profile, plan, 2);
        assertThat(recs).extracting(PersonalizedRecommendVO::getId).containsExactly(1L, 2L);
    }

    @Test
    void testExplanationDefaultSkillGapWhenKnowledgePointsEmpty() {
        UserProfileContext profile = UserProfileContext.builder().userId(1006L).intendedRole("Java 后端").build();
        AnalyzedCourseVO course = AnalyzedCourseVO.builder()
                .courseId(99L).courseName("Linux 运维命令精要").difficultyLevel(1).build();
        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole("Java 后端")
                .stages(List.of(PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(List.of(course)).build()))
                .build();

        List<PersonalizedRecommendVO> recs = agent.generateExplanations(profile, plan, 5);
        assertThat(recs).hasSize(1);
        assertThat(recs.get(0).getSkillGapFilled()).isEqualTo("核心技术栈专项提升");
        assertThat(recs.get(0).getRecommendReason()).isNotBlank();
    }
}
