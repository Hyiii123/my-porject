package com.zhiwen.education.ai.tools.remediation;

import com.zhiwen.education.ai.rag.graph.KnowledgeGraphRagService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.*;
import java.util.function.Function;

/**
 * 知识图谱自适应补救诊断工具 (AdaptiveRemediationTool)。
 */
@Component("adaptiveRemediationTool")
public class AdaptiveRemediationTool implements Function<AdaptiveRemediationRequest, RemediationPlanDTO> {

    private static final Logger log = LoggerFactory.getLogger(AdaptiveRemediationTool.class);

    private final KnowledgeGraphRagService graphService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.education.ai.rag.provider.ICourseDocumentProvider courseDocumentProvider;

    public AdaptiveRemediationTool(KnowledgeGraphRagService graphService) {
        this.graphService = graphService;
    }

    @Override
    public RemediationPlanDTO apply(AdaptiveRemediationRequest request) {
        String concept = request != null && StringUtils.hasText(request.getWeakConcept()) ? request.getWeakConcept().trim() : "";
        if (concept.isEmpty()) {
            RemediationPlanDTO empty = new RemediationPlanDTO();
            empty.setTargetConcept("");
            empty.setPrerequisiteClosureChain(List.of());
            empty.setMissingFoundationalConcepts(List.of());
            empty.setRemedialActionTasks(List.of());
            empty.setRecommendedCourseIds(List.of());
            empty.setDiagnosticExplanation("请先指定具体的薄弱知识点后再生成补救路径。");
            return empty;
        }
        log.info("[AdaptiveRemediationTool] 收到学员知识闭包诊断请求: userId={}, weakConcept={}",
                request != null ? request.getUserId() : null, concept);

        RemediationPlanDTO plan = new RemediationPlanDTO();
        plan.setTargetConcept(concept);

        List<String> closure = graphService.computePrerequisiteChain(concept);
        plan.setPrerequisiteClosureChain(closure);

        List<String> foundational = new ArrayList<>();
        if (!closure.isEmpty()) {
            foundational.add(closure.get(0));
            if (closure.size() > 1) {
                foundational.add(closure.get(1));
            }
        } else {
            foundational.add(concept + " 核心原理与底层基础");
        }
        plan.setMissingFoundationalConcepts(foundational);

        List<Map<String, Object>> tasks = new ArrayList<>();
        int step = 1;
        for (String c : closure) {
            int currentStep = step++;
            Map<String, Object> task = new LinkedHashMap<>();
            task.put("step", currentStep);
            task.put("concept", c);
            task.put("actionType", currentStep == 1 ? "基础概念速通回顾 (15分钟)" : "核心源码调试与动手测验");
            task.put("targetProficiency", 80);
            tasks.add(task);
        }
        plan.setRemedialActionTasks(tasks);

        // 动态检索匹配补救概念的真实课程 ID（移除硬编码 [101L, 102L, 103L]）
        List<Long> matchedIds = new ArrayList<>();
        if (courseDocumentProvider != null) {
            try {
                String searchQuery = String.join(" ", foundational) + " " + concept;
                List<Map<String, Object>> docs = courseDocumentProvider.searchDenseCandidates(searchQuery, 6);
                if (docs != null) {
                    for (Map<String, Object> doc : docs) {
                        Object idObj = doc.get("id") != null ? doc.get("id") : doc.get("courseId");
                        if (idObj != null) {
                            try {
                                Long cid = Long.valueOf(String.valueOf(idObj));
                                if (!matchedIds.contains(cid)) {
                                    matchedIds.add(cid);
                                }
                            } catch (NumberFormatException ignored) {}
                        }
                        if (matchedIds.size() >= 3) break;
                    }
                }
            } catch (Exception ex) {
                log.debug("[AdaptiveRemediationTool] 动态匹配补救课程异常: {}", ex.getMessage());
            }
        }
        plan.setRecommendedCourseIds(matchedIds);
        plan.setDiagnosticExplanation(String.format(
                "经知识图谱拓扑闭包分析，学员在【%s】产生认知阻滞的根因，在于前置基石【%s】的熟练度不足。已自动生成由浅入深的 %d 步针对性追溯补救路径。",
                concept, String.join("、", foundational), tasks.size()));

        return plan;
    }
}
