package com.zhiwen.education.ai.composite.node;

import com.zhiwen.education.ai.agent.CourseAnalysisAgent;
import com.zhiwen.education.ai.agent.PathPlanningAgent;
import com.zhiwen.education.ai.agent.RecommendationAgent;
import com.zhiwen.education.ai.client.ThirdPartyAiClient;
import com.zhiwen.education.ai.composite.model.PlanPatch;
import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import com.zhiwen.education.ai.model.AnalyzedCourseVO;
import com.zhiwen.education.ai.model.CandidateCourseDTO;
import com.zhiwen.education.ai.model.LearningPathPlan;
import com.zhiwen.education.ai.model.UserProfileContext;
import com.zhiwen.education.ai.tools.market.JobMarketQueryRequest;
import com.zhiwen.education.ai.tools.market.JobMarketRadarTool;
import com.zhiwen.education.ai.tools.market.JobMarketTrackInfo;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 复合架构模式 5：大厂技术总监节点 (IndustryArchitectNode)。
 */
@Component
public class IndustryArchitectNode extends AbstractDebateNode {

    private final RecommendationAgent recommendationAgent;
    private final CourseAnalysisAgent courseAnalysisAgent;
    private final PathPlanningAgent pathPlanningAgent;
    private final JobMarketRadarTool marketRadarTool;

    public IndustryArchitectNode(RecommendationAgent recommendationAgent,
                                 CourseAnalysisAgent courseAnalysisAgent,
                                 PathPlanningAgent pathPlanningAgent,
                                 @Autowired(required = false) ThirdPartyAiClient aiClient,
                                 @Autowired(required = false) JobMarketRadarTool marketRadarTool) {
        super(aiClient);
        this.recommendationAgent = recommendationAgent;
        this.courseAnalysisAgent = courseAnalysisAgent;
        this.pathPlanningAgent = pathPlanningAgent;
        this.marketRadarTool = marketRadarTool;
    }

    @Override
    protected String speakerCode() {
        return "IndustryArchitect";
    }

    @Override
    protected String speakerDisplayName() {
        return "大厂技术总监";
    }

    public void proposeInitialPlan(DebateBlackboardState state) {
        long tStart = System.currentTimeMillis();
        UserProfileContext profile = state.getUserProfile();
        String role = state.getIntendedRole() != null ? state.getIntendedRole() : "全栈架构师";

        List<CandidateCourseDTO> candidates = recommendationAgent.recallCandidates(profile, 14);
        state.setCandidateCourses(candidates);
        if (candidates != null) {
            for (CandidateCourseDTO cand : candidates) {
                if (cand.getFeatureMap() != null && cand.getFeatureMap().get("traceAudit") instanceof Map<?, ?> rawAudit) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> auditMap = new LinkedHashMap<>((Map<String, Object>) rawAudit);
                    state.setTraceAudit(auditMap);
                    break;
                }
            }
        }

        List<AnalyzedCourseVO> analyzed = courseAnalysisAgent.analyzeCourses(candidates, profile);
        state.setAnalyzedCourses(analyzed);

        LearningPathPlan initialPlan = pathPlanningAgent.planPath(profile, analyzed, state.getCustomOverrides());
        state.setCurrentDraftPlan(initialPlan);

        JobMarketTrackInfo marketInfo = marketRadarTool != null
                ? marketRadarTool.apply(new JobMarketQueryRequest(role)) : null;

        String marketText = marketInfo != null ? String.format("【前沿行情】市场热度【%d分】，平均薪资【%s】，高频技术栈【%s】。",
                marketInfo.getDemandIndex(), marketInfo.getAvgSalaryRange(),
                String.join("/", marketInfo.getHotKeywords().subList(0, Math.min(4, marketInfo.getHotKeywords().size())))) : "";
        String marketNote = marketInfo != null
                ? String.format("【招聘趋势：%s | 平均薪资：%s】", marketInfo.getDemandTrend(), marketInfo.getAvgSalaryRange()) : "";

        String arg = generateArgument(
                "你是一线大厂资深架构师和技术委员会专家。你的职责是把关企业级硬核标准与技术胜任力。请针对目标岗位提出首版4阶段进阶方案的专业立论理由（不超过100字）。",
                String.format("目标岗位：%s，%s已规划课程：%d门，预估学时：%dh。请说明你的设计初衷与大厂刚需。",
                        role, marketText, initialPlan.getTotalCourses(), initialPlan.getTotalEstimatedHours()),
                String.format("针对【%s】岗位标准 %s，我基于一线大厂胜任力图谱规划了 4 阶段进阶方案，共 %d 门专业课。核心聚焦企业级实战标准，必须满足招聘硬指标！",
                        role, marketNote, initialPlan.getTotalCourses()));

        recordDebateTurn(state, state.getCurrentRound(), "PROPOSE", "GlobalCurriculum", arg,
                String.format("总课程: %d 门, 预估总学时: %dh", initialPlan.getTotalCourses(), initialPlan.getTotalEstimatedHours()),
                null, "IndustryArchitectNode", tStart);
        log.info("[IndustryArchitectNode] 初始方案已发布至黑板: 课程数={}, 学时={}h",
                initialPlan.getTotalCourses(), initialPlan.getTotalEstimatedHours());
    }

    public void reflectAndCompromise(DebateBlackboardState state) {
        long tStart = System.currentTimeMillis();
        String role = state.getIntendedRole() != null ? state.getIntendedRole() : "技术工程师";

        Map<String, Object> directives = state.getRefinementDirectives();
        Map<String, Object> effectiveDirectives = new HashMap<>();
        if (state.getCustomOverrides() != null) {
            effectiveDirectives.putAll(state.getCustomOverrides());
        }
        if (directives != null) {
            effectiveDirectives.putAll(directives);
        }
        effectiveDirectives.put("fixPrerequisiteInversion", true);
        effectiveDirectives.put("smoothDifficultyTransition", true);

        List<AnalyzedCourseVO> analyzed = state.getAnalyzedCourses();
        LearningPathPlan rePlanned = pathPlanningAgent.planPath(state.getUserProfile(), analyzed, effectiveDirectives);

        AnalyzedCourseVO transitionalCourse = null;
        if (analyzed != null && !analyzed.isEmpty()) {
            Set<Long> alreadyPlannedIds = (rePlanned != null && rePlanned.getStages() != null)
                    ? rePlanned.getStages().stream()
                    .filter(s -> s.getCourses() != null)
                    .flatMap(s -> s.getCourses().stream())
                    .map(AnalyzedCourseVO::getCourseId)
                    .collect(Collectors.toSet())
                    : Collections.emptySet();
            transitionalCourse = analyzed.stream()
                    .filter(c -> !alreadyPlannedIds.contains(c.getCourseId()))
                    .filter(c -> c.getDifficultyLevel() != null && c.getDifficultyLevel() <= 2)
                    .findFirst().orElse(null);
        }

        if (rePlanned != null && rePlanned.getStages() != null && !rePlanned.getStages().isEmpty()) {
            state.setCurrentDraftPlan(rePlanned);
        }

        PlanPatch patch = PlanPatch.builder()
                .targetStageIndex(2)
                .adjustedDifficulty(2)
                .hoursAdjustment(-5)
                .insertCourses(transitionalCourse != null ? List.of(transitionalCourse) : Collections.emptyList())
                .rationale("全面采纳质检法官指令与学情导师意见：执行 Kahn DAG 拓扑重排，软化阶段 2 理论坡度，插入渐进式过渡模块")
                .build();

        String directiveSummary = directives != null && !directives.isEmpty()
                ? String.join("、", directives.keySet()) : "平滑阶段坡度与先修重排";

        String arg = generateArgument(
                "你是一线大厂资深架构师和技术委员会专家。面对学情导师关于认知负荷的质疑和质检法官的量化修正指令，请陈述你的折中反思和技术妥协举措（控制在90字内）。",
                String.format("目标岗位：%s，已响应质检指令【%s】执行了全局先修拓扑重排，并在阶段2插入实战过渡。请说明妥协理由。",
                        role, directiveSummary),
                String.format("我充分理解学情导师与质检法官的量化反馈。针对【%s】指令，我已响应下调阶段 2 理论深度，通过 Kahn DAG 拓扑修正消除先修断层，并插入过渡实战模块，确保既防劝退又保就业硬核标准！",
                        directiveSummary));

        recordDebateTurn(state, state.getCurrentRound(), "COMPROMISE", "Stage 2 & Global Topology", arg,
                "已响应质检指令执行拓扑自适应重排：消除先修倒置，软化认知坡度",
                patch, "IndustryArchitectNode_Compromise", tStart);
        log.info("[IndustryArchitectNode] 响应修正指令已完成自适应重排并应用补丁至黑板: 指令集={}", directiveSummary);
    }
}
