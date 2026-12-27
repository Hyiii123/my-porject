package com.zhiwen.education.ai.agent;

import com.zhiwen.education.ai.model.AnalyzedCourseVO;
import com.zhiwen.education.ai.model.LearningPathPlan;
import com.zhiwen.education.ai.model.PathStageVO;
import com.zhiwen.education.ai.model.UserProfileContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PathPlanningAgentTest {

    private PathPlanningAgent agent;

    @BeforeEach
    void setUp() {
        agent = new PathPlanningAgent();
    }

    @Test
    void testPlanPathPrunesUnrelatedDomainCourses() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1001L)
                .intendedRole("Java 后端开发工程师 (日常实习/校招)")
                .preferredDifficulty(1)
                .build();

        AnalyzedCourseVO javaCourse = AnalyzedCourseVO.builder()
                .courseId(4L)
                .courseName("Java SpringBoot 核心技术精讲")
                .difficultyLevel(1)
                .coreKnowledgePoints(Arrays.asList("Java", "SpringBoot", "IoC", "AOP"))
                .prerequisiteSkills(List.of("Java基础"))
                .matchScore(95.0)
                .build();

        AnalyzedCourseVO mysqlCourse = AnalyzedCourseVO.builder()
                .courseId(8L)
                .courseName("MySQL 数据库设计与 SQL 优化")
                .difficultyLevel(1)
                .coreKnowledgePoints(Arrays.asList("MySQL", "SQL优化", "B+树索引"))
                .prerequisiteSkills(List.of("计算机基础"))
                .matchScore(92.0)
                .build();

        AnalyzedCourseVO rustCourse = AnalyzedCourseVO.builder()
                .courseId(63L)
                .courseName("Rust 语言入门与所有权机制核心解析")
                .difficultyLevel(1)
                .coreKnowledgePoints(Arrays.asList("Rust", "所有权", "生命周期"))
                .prerequisiteSkills(List.of("C语言"))
                .matchScore(88.0)
                .build();

        AnalyzedCourseVO nlpCourse = AnalyzedCourseVO.builder()
                .courseId(225L)
                .courseName("中文分词、词向量 (Word2Vec) 与情感分析实战")
                .difficultyLevel(1)
                .coreKnowledgePoints(Arrays.asList("NLP", "Word2Vec", "Python"))
                .prerequisiteSkills(List.of("Python基础"))
                .matchScore(85.0)
                .build();

        AnalyzedCourseVO dataxCourse = AnalyzedCourseVO.builder()
                .courseId(254L)
                .courseName("DataX / Sqoop 异构数据源高效全量与增量同步")
                .difficultyLevel(2)
                .coreKnowledgePoints(Arrays.asList("DataX", "Sqoop", "大数据同步"))
                .prerequisiteSkills(Arrays.asList("Java", "Linux"))
                .matchScore(82.0)
                .build();

        List<AnalyzedCourseVO> candidates = Arrays.asList(javaCourse, mysqlCourse, rustCourse, nlpCourse, dataxCourse);

        LearningPathPlan plan = agent.planPath(profile, candidates);

        assertThat(plan).isNotNull();
        List<Long> plannedIds = new ArrayList<>();
        for (PathStageVO stage : plan.getStages()) {
            for (AnalyzedCourseVO c : stage.getCourses()) {
                plannedIds.add(c.getCourseId());
            }
        }

        // 验证：严格包含 Java 和 MySQL 课程
        assertThat(plannedIds).contains(4L, 8L);
        // 验证：非对口学科孤岛课程（Rust、NLP、DataX）被全部剔除
        assertThat(plannedIds).doesNotContain(63L, 225L, 254L);
    }

    @Test
    void testPlanPathKahnDagOrdering() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1001L)
                .intendedRole("Java 后端开发工程师")
                .build();

        AnalyzedCourseVO javaBasic = AnalyzedCourseVO.builder()
                .courseId(1L)
                .courseName("Java 核心编程基础")
                .difficultyLevel(1)
                .coreKnowledgePoints(List.of("Java基础"))
                .matchScore(90.0)
                .build();

        AnalyzedCourseVO springBoot = AnalyzedCourseVO.builder()
                .courseId(2L)
                .courseName("Spring Boot 微服务开发")
                .difficultyLevel(2)
                .coreKnowledgePoints(List.of("SpringBoot"))
                .prerequisiteSkills(List.of("Java核心编程基础"))
                .matchScore(92.0)
                .build();

        LearningPathPlan plan = agent.planPath(profile, Arrays.asList(springBoot, javaBasic));

        assertThat(plan).isNotNull();
        List<Long> orderedIds = new ArrayList<>();
        for (PathStageVO stage : plan.getStages()) {
            for (AnalyzedCourseVO c : stage.getCourses()) {
                orderedIds.add(c.getCourseId());
            }
        }

        assertThat(orderedIds).containsExactly(1L, 2L);
    }

    @Test
    void testPlanPathEmptyCandidatesReturnsEmptyPlan() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1002L)
                .intendedRole("Java 后端开发工程师")
                .build();

        LearningPathPlan plan = agent.planPath(profile, Collections.emptyList());
        assertThat(plan).isNotNull();
        assertThat(plan.getTotalCourses()).isEqualTo(0);
        assertThat(plan.getTotalEstimatedHours()).isEqualTo(0);
        assertThat(plan.getStages()).isEmpty();
    }

    @Test
    void testPlanPathRespectsHumanInTheLoopExcludedCourseIds() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1003L)
                .intendedRole("Java 后端开发工程师")
                .build();

        AnalyzedCourseVO c1 = AnalyzedCourseVO.builder()
                .courseId(10L).courseName("Java 核心编程基础").difficultyLevel(1)
                .coreKnowledgePoints(List.of("Java")).matchScore(90.0).build();
        AnalyzedCourseVO c2 = AnalyzedCourseVO.builder()
                .courseId(20L).courseName("MySQL 索引与事务调优").difficultyLevel(2)
                .coreKnowledgePoints(List.of("MySQL")).matchScore(91.0).build();

        LearningPathPlan plan = agent.planPath(profile, Arrays.asList(c1, c2),
                java.util.Map.of("excludedCourseIds", List.of(20L)));

        List<Long> plannedIds = plan.getStages().stream()
                .flatMap(s -> s.getCourses().stream())
                .map(AnalyzedCourseVO::getCourseId).toList();
        assertThat(plannedIds).containsExactly(10L);
        assertThat(plannedIds).doesNotContain(20L);
    }

    @Test
    void testPlanPathThreeHopChainAndDeterministicTieBreaking() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1004L)
                .intendedRole("Java 后端开发工程师")
                .build();

        AnalyzedCourseVO c1 = AnalyzedCourseVO.builder()
                .courseId(1L).courseName("Java 核心编程基础").difficultyLevel(1)
                .coreKnowledgePoints(List.of("Java基础")).matchScore(88.0).build();
        AnalyzedCourseVO c2 = AnalyzedCourseVO.builder()
                .courseId(2L).courseName("Spring Boot 微服务开发").difficultyLevel(2)
                .prerequisiteSkills(List.of("Java 核心编程基础"))
                .coreKnowledgePoints(List.of("SpringBoot")).matchScore(92.0).build();
        AnalyzedCourseVO c3 = AnalyzedCourseVO.builder()
                .courseId(3L).courseName("Spring Cloud 微服务治理架构").difficultyLevel(3)
                .prerequisiteSkills(List.of("Spring Boot 微服务开发"))
                .coreKnowledgePoints(List.of("SpringCloud")).matchScore(95.0).build();

        LearningPathPlan plan = agent.planPath(profile, Arrays.asList(c3, c2, c1));
        List<Long> orderedIds = plan.getStages().stream()
                .flatMap(s -> s.getCourses().stream())
                .map(AnalyzedCourseVO::getCourseId).toList();
        assertThat(orderedIds).containsExactly(1L, 2L, 3L);
    }

    @Test
    void testPlanPathHandlesCyclicPrerequisitesSafely() {
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1005L)
                .intendedRole("Java 后端开发工程师")
                .build();

        AnalyzedCourseVO a = AnalyzedCourseVO.builder()
                .courseId(11L).courseName("Java 并发编程核心").difficultyLevel(2)
                .prerequisiteSkills(List.of("JVM 性能调优实战"))
                .coreKnowledgePoints(List.of("Java", "并发")).matchScore(90.0).build();
        AnalyzedCourseVO b = AnalyzedCourseVO.builder()
                .courseId(12L).courseName("JVM 性能调优实战").difficultyLevel(2)
                .prerequisiteSkills(List.of("Java 并发编程核心"))
                .coreKnowledgePoints(List.of("JVM", "Java")).matchScore(89.0).build();

        LearningPathPlan plan = agent.planPath(profile, Arrays.asList(a, b));
        List<Long> orderedIds = plan.getStages().stream()
                .flatMap(s -> s.getCourses().stream())
                .map(AnalyzedCourseVO::getCourseId).toList();
        assertThat(orderedIds).containsExactlyInAnyOrder(11L, 12L);
    }

    @Test
    void testPathCriticAuditsValidSmoothPlanPasses() {
        PathCriticAgent critic = new PathCriticAgent();
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1006L).intendedRole("Java 后端开发工程师").preferredDifficulty(1).build();

        AnalyzedCourseVO d1 = AnalyzedCourseVO.builder()
                .courseId(1L).courseName("Java 核心语法入门基础").difficultyLevel(1)
                .coreKnowledgePoints(List.of("Java")).matchScore(92.0).build();
        AnalyzedCourseVO d2 = AnalyzedCourseVO.builder()
                .courseId(2L).courseName("Spring Boot 工程应用开发").difficultyLevel(2)
                .prerequisiteSkills(List.of("Java 核心语法入门基础"))
                .coreKnowledgePoints(List.of("SpringBoot")).matchScore(93.0).build();
        AnalyzedCourseVO d3 = AnalyzedCourseVO.builder()
                .courseId(3L).courseName("分布式微服务架构实战").difficultyLevel(3)
                .prerequisiteSkills(List.of("Spring Boot 工程应用开发"))
                .coreKnowledgePoints(List.of("微服务")).matchScore(95.0).build();

        LearningPathPlan plan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .totalCourses(3).totalEstimatedHours(72)
                .stages(Arrays.asList(
                        PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(List.of(d1)).estimatedHours(20).build(),
                        PathStageVO.builder().stageIndex(2).stageName("阶段二").courses(List.of(d2)).estimatedHours(24).build(),
                        PathStageVO.builder().stageIndex(3).stageName("阶段三").courses(List.of(d3)).estimatedHours(28).build()
                )).build();

        com.zhiwen.education.ai.model.CriticReport report = critic.auditPathPlan(plan, profile);
        assertThat(report.getPassed()).isTrue();
        assertThat(report.getOverallScore()).isGreaterThanOrEqualTo(80);
        assertThat(report.getTopologyValid()).isTrue();
    }

    @Test
    void testPathCriticRejectsEmptyPlanAndInvertedPrerequisites() {
        PathCriticAgent critic = new PathCriticAgent();
        UserProfileContext profile = UserProfileContext.builder()
                .userId(1007L).intendedRole("Java 后端开发工程师").preferredDifficulty(1).build();

        com.zhiwen.education.ai.model.CriticReport emptyReport = critic.auditPathPlan(null, profile);
        assertThat(emptyReport.getPassed()).isFalse();
        assertThat(emptyReport.getRefinementDirectives()).containsKey("needFullReplan");

        AnalyzedCourseVO adv = AnalyzedCourseVO.builder()
                .courseId(30L).courseName("分布式微服务内核高并发架构调优").difficultyLevel(3)
                .prerequisiteSkills(List.of("Java 零基础语法入门"))
                .coreKnowledgePoints(List.of("微服务")).matchScore(95.0).build();
        AnalyzedCourseVO basic = AnalyzedCourseVO.builder()
                .courseId(31L).courseName("Java 零基础语法入门").difficultyLevel(1)
                .coreKnowledgePoints(List.of("Java")).matchScore(88.0).build();

        LearningPathPlan badPlan = LearningPathPlan.builder()
                .intendedRole(profile.getIntendedRole())
                .totalCourses(2).totalEstimatedHours(60)
                .stages(Arrays.asList(
                        PathStageVO.builder().stageIndex(1).stageName("阶段一").courses(List.of(adv)).estimatedHours(36).build(),
                        PathStageVO.builder().stageIndex(2).stageName("阶段二").courses(Collections.emptyList()).estimatedHours(0).build(),
                        PathStageVO.builder().stageIndex(3).stageName("阶段三").courses(List.of(basic)).estimatedHours(24).build()
                )).build();

        com.zhiwen.education.ai.model.CriticReport badReport = critic.auditPathPlan(badPlan, profile);
        assertThat(badReport.getPassed()).isFalse();
        assertThat(badReport.getOverallScore()).isLessThan(80);
        assertThat(badReport.getDetectedAnomalies()).isNotEmpty();
    }
}
