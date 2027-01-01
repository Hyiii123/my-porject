package com.zhiwen.education.ai;

import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.education.ai.algorithm.bkt.BayesianKnowledgeTracingEngine;
import com.zhiwen.education.ai.algorithm.bkt.KnowledgePointMasteryVO;
import com.zhiwen.education.ai.algorithm.bkt.KnowledgeTracingService;
import com.zhiwen.education.ai.client.ThirdPartyAiClient;
import com.zhiwen.education.ai.config.AiRecommendProperties;
import com.zhiwen.education.ai.tools.sandbox.CodeExecutionRequest;
import com.zhiwen.education.ai.tools.sandbox.CodeExecutionResult;
import com.zhiwen.education.ai.tools.sandbox.JavaSandboxRunner;
import com.zhiwen.education.controller.EducationPortalController;
import com.zhiwen.education.service.IEduCategoryService;
import com.zhiwen.education.service.IEduCourseService;
import com.zhiwen.education.service.IEduDashboardService;
import com.zhiwen.education.service.IEduExamService;
import com.zhiwen.education.service.IEduInteractionService;
import com.zhiwen.education.service.IEduLearningService;
import com.zhiwen.education.service.IEduRecommendService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 9 项系统深度优化定向离线回归测试（零本地端口、零外部网络依赖）。
 */
class Opt9TargetedVerificationTest {

    @Test
    void testJavaSubprocessSandboxExecutionAndTimeoutIsolation() {
        JavaSandboxRunner runner = new JavaSandboxRunner();

        // 0. 生产安全默认态：未显式启用时必须直接拒绝执行（防容器内 RCE）
        CodeExecutionRequest defaultReq = new CodeExecutionRequest();
        defaultReq.setLanguage("java");
        defaultReq.setSourceCode("public class Main { public static void main(String[] args) { System.out.println(\"BLOCKED\"); } }");
        assertThat(runner.execute(defaultReq).getStatus()).isEqualTo("SECURITY_VIOLATION");

        // 以下子进程隔离能力测试仅在单测内显式开启开关验证
        org.springframework.test.util.ReflectionTestUtils.setField(runner, "sandboxEnabled", true);

        // 1. 正常 Java 代码独立子进程编译与输出捕获
        CodeExecutionRequest okReq = new CodeExecutionRequest();
        okReq.setLanguage("java");
        okReq.setTimeoutMs(3000);
        okReq.setSourceCode("public class Main { public static void main(String[] args) { System.out.println(\"SANDBOX_OK_42\"); } }");
        CodeExecutionResult okRes = runner.execute(okReq);
        assertThat(okRes.getStatus()).isEqualTo("SUCCESS");
        assertThat(okRes.getStdout()).contains("SANDBOX_OK_42");

        // 2. 安全词法拦截 Runtime.getRuntime()
        CodeExecutionRequest secReq = new CodeExecutionRequest();
        secReq.setLanguage("java");
        secReq.setSourceCode("public class Hack { public static void main(String[] args) throws Exception { Runtime.getRuntime().exec(\"ls\"); } }");
        CodeExecutionResult secRes = runner.execute(secReq);
        assertThat(secRes.getStatus()).isEqualTo("SECURITY_VIOLATION");

        // 3. 死循环强杀验证（独立子进程 destroyForcibly，不拖垮宿主 JVM）
        CodeExecutionRequest loopReq = new CodeExecutionRequest();
        loopReq.setLanguage("java");
        loopReq.setTimeoutMs(1000);
        loopReq.setSourceCode("public class Loop { public static void main(String[] args) { while(true) {} } }");
        CodeExecutionResult loopRes = runner.execute(loopReq);
        assertThat(loopRes.getStatus()).isEqualTo("TIMEOUT");
    }

    @Test
    void testBktForgetTimeDecayQuestionTypesAndInterviewFeedback() {
        BayesianKnowledgeTracingEngine engine = new BayesianKnowledgeTracingEngine();

        // 1. Ebbinghaus 遗忘衰减：间隔 30 天未复习，先验掌握度必须严格低于 0 天先验
        double freshPrior = engine.applyForgettingDecay(0.85, 0.0, 2);
        double decayedPrior = engine.applyForgettingDecay(0.85, 30.0, 2);
        assertThat(decayedPrior).isLessThan(freshPrior);
        assertThat(decayedPrior).isGreaterThanOrEqualTo(0.15);

        // 2. 编程沙箱题(极低猜测率)做对的掌握度后验增益 > 选择题(高猜测率)
        double afterChoice = engine.updateMastery(0.40, true, 0.0, 1, BayesianKnowledgeTracingEngine.QuestionType.CHOICE);
        double afterCoding = engine.updateMastery(0.40, true, 0.0, 1, BayesianKnowledgeTracingEngine.QuestionType.CODING);
        assertThat(afterCoding).isGreaterThan(afterChoice);

        // 3. 多行为学情闭环：模拟面试回流薄弱项与擅长项
        KnowledgeTracingService service = new KnowledgeTracingService(engine, null);
        List<KnowledgePointMasteryVO> updated = service.recordInterviewFeedback(
                9001L,
                List.of("分布式锁看门狗"),
                List.of("Spring三级缓存")
        );
        assertThat(updated).hasSize(2);
        assertThat(updated.get(0).getMasteryProbability()).isLessThan(updated.get(1).getMasteryProbability());
    }

    @Test
    void testStreamGenerateSmoothFallbackChunks() {
        AiRecommendProperties props = new AiRecommendProperties();
        props.setEnabled(false); // 离线测试不发外网
        ThirdPartyAiClient client = new ThirdPartyAiClient(props, null, null, null);

        List<String> chunks = new ArrayList<>();
        String fallback = "已完成多目标重排与拓扑校验，交付四阶段路线。";
        String out = client.streamGenerate("sys", "user", fallback, chunks::add);

        assertThat(out).isEqualTo(fallback);
        assertThat(chunks).hasSizeGreaterThanOrEqualTo(2);
        assertThat(String.join("", chunks)).isEqualTo(fallback);
    }

    @Test
    @SuppressWarnings("unchecked")
    void testKahnDagValidatorValidAndCyclicGraphs() {
        EducationPortalController controller = new EducationPortalController(
                mock(IEduCategoryService.class),
                mock(IEduCourseService.class),
                mock(IEduRecommendService.class),
                mock(IEduLearningService.class),
                mock(IEduInteractionService.class),
                mock(IEduExamService.class),
                mock(IEduDashboardService.class));

        // 1. 合法 DAG：A -> B -> C
        Map<String, Object> validBody = Map.of(
                "nodes", List.of(
                        Map.of("id", "A", "name", "Java基础", "difficulty", 1),
                        Map.of("id", "B", "name", "SpringBoot实战", "difficulty", 2),
                        Map.of("id", "C", "name", "微服务架构", "difficulty", 3)
                ),
                "edges", List.of(
                        Map.of("from", "A", "to", "B"),
                        Map.of("from", "B", "to", "C")
                )
        );
        AjaxResult okRes = controller.validateCoursePrerequisiteDag(validBody);
        Map<String, Object> okData = (Map<String, Object>) okRes.get(AjaxResult.DATA_TAG);
        assertThat(okData.get("valid")).isEqualTo(true);
        assertThat((List<String>) okData.get("topologicalOrder")).containsExactly("A", "B", "C");
        assertThat((List<?>) okData.get("cycleNodes")).isEmpty();

        // 2. 非法环路：A -> B -> C -> A
        Map<String, Object> cycleBody = Map.of(
                "nodes", List.of(
                        Map.of("id", "A", "name", "课程A", "difficulty", 1),
                        Map.of("id", "B", "name", "课程B", "difficulty", 2),
                        Map.of("id", "C", "name", "课程C", "difficulty", 3)
                ),
                "edges", List.of(
                        Map.of("from", "A", "to", "B"),
                        Map.of("from", "B", "to", "C"),
                        Map.of("from", "C", "to", "A")
                )
        );
        AjaxResult cycRes = controller.validateCoursePrerequisiteDag(cycleBody);
        Map<String, Object> cycData = (Map<String, Object>) cycRes.get(AjaxResult.DATA_TAG);
        assertThat(cycData.get("valid")).isEqualTo(false);
        assertThat((List<?>) cycData.get("cycleNodes")).hasSize(3);
    }
}
