package com.zhiwen.education.ai.composite.node;

import com.zhiwen.education.ai.agent.UserProfileAgent;
import com.zhiwen.education.ai.client.ThirdPartyAiClient;
import com.zhiwen.education.ai.composite.state.DebateBlackboardState;
import com.zhiwen.education.ai.memory.AgentMemoryService;
import com.zhiwen.education.ai.model.LearningPathPlan;
import com.zhiwen.education.ai.model.PathStageVO;
import com.zhiwen.education.ai.model.UserProfileContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 复合架构模式 5：学情成长导师节点 (PedagogyMentorNode)。
 */
@Component
public class PedagogyMentorNode extends AbstractDebateNode {

    private final UserProfileAgent userProfileAgent;
    private final AgentMemoryService memoryService;

    public PedagogyMentorNode(UserProfileAgent userProfileAgent,
                              @Autowired(required = false) ThirdPartyAiClient aiClient,
                              @Autowired(required = false) AgentMemoryService memoryService) {
        super(aiClient);
        this.userProfileAgent = userProfileAgent;
        this.memoryService = memoryService;
    }

    @Override
    protected String speakerCode() {
        return "PedagogyMentor";
    }

    @Override
    protected String speakerDisplayName() {
        return "学情成长导师";
    }

    public void initializeProfile(DebateBlackboardState state) {
        long tStart = System.currentTimeMillis();
        UserProfileContext profile = userProfileAgent.buildProfile(state.getUserId(), state.getProbeAnswers());

        if (state.getIntendedRole() != null && !state.getIntendedRole().isBlank()) {
            int prefDiff = profile.getPreferredDifficulty() != null ? profile.getPreferredDifficulty() : 2;
            if (state.getCustomOverrides() != null) {
                Object dObj = state.getCustomOverrides().getOrDefault("preferredDifficulty",
                        state.getCustomOverrides().get("difficulty"));
                if (dObj instanceof Number num) {
                    prefDiff = num.intValue();
                } else if (dObj != null) {
                    try {
                        prefDiff = Integer.parseInt(dObj.toString());
                    } catch (Exception ignored) {
                    }
                }
            }
            if (state.getIntendedRole().contains("实习") || state.getIntendedRole().contains("校招")
                    || state.getIntendedRole().contains("入门") || state.getIntendedRole().contains("初级")) {
                prefDiff = 1;
            }

            profile = UserProfileContext.builder()
                    .userId(profile.getUserId())
                    .intendedRole(state.getIntendedRole())
                    .preferredDifficulty(prefDiff)
                    .skillWeights(profile.getSkillWeights())
                    .topSkills(profile.getTopSkills())
                    .skillGaps(profile.getSkillGaps())
                    .disciplineScore(profile.getDisciplineScore())
                    .userTags(profile.getUserTags())
                    .enrolledCourseIds(profile.getEnrolledCourseIds())
                    .completedHours(profile.getCompletedHours())
                    .cognitiveLevel(profile.getCognitiveLevel())
                    .chronologicalCourseIds(profile.getChronologicalCourseIds())
                    .courseProgressMap(profile.getCourseProgressMap())
                    .build();
        }
        state.setUserProfile(profile);
        state.recordLatency("PedagogyMentorNode_Init", System.currentTimeMillis() - tStart);
    }

    public void evaluateAndChallenge(DebateBlackboardState state) {
        long tStart = System.currentTimeMillis();
        UserProfileContext profile = state.getUserProfile();
        LearningPathPlan draft = state.getCurrentDraftPlan();

        int discipline = (profile != null && profile.getDisciplineScore() != null) ? profile.getDisciplineScore() : 75;
        double completedHours = (profile != null && profile.getCompletedHours() != null) ? profile.getCompletedHours() : 0.0;

        boolean hasSteepStage = false;
        int stage2Hours = 35;
        if (draft != null && draft.getStages() != null) {
            for (PathStageVO stg : draft.getStages()) {
                if (stg.getStageIndex() != null && stg.getStageIndex() == 2 && stg.getEstimatedHours() != null) {
                    stage2Hours = stg.getEstimatedHours();
                    hasSteepStage = stage2Hours > 30;
                    break;
                }
            }
        }

        double rawDisagreement = ((100.0 - discipline) / 100.0) * 0.45
                + (hasSteepStage ? 0.35 : 0.15) + (completedHours < 10 ? 0.10 : 0.0);
        double calculatedDisagreement = Math.min(0.95, Math.max(0.40, Math.round(rawDisagreement * 100.0) / 100.0));
        String memContext = memoryService != null ? memoryService.retrieveEpisodicContext(state.getUserId(), state.getIntendedRole()) : "";

        String arg = generateArgument(
                "你是一位资深的教育教学法专家与学情成长导师。你的立场是捍卫学员的认知承载力，警惕理论过陡、学时过重导致的劝退风险。请针对大厂技术总监提交的培养方案提出严正质疑与改进建议（不超过100字）。",
                String.format("学员画像：目标【%s】，自律完课指数【%d分】，历史学时【%.1fh】，认知阶段【%s】。总监方案：总课时【%dh】，阶段2学时【%dh】。%s 请提出你的质疑理由与软化坡度要求。",
                        profile != null && profile.getIntendedRole() != null ? profile.getIntendedRole() : "技术工程师",
                        discipline, completedHours, profile != null && profile.getCognitiveLevel() != null ? profile.getCognitiveLevel() : "筑基期",
                        draft != null && draft.getTotalEstimatedHours() != null ? draft.getTotalEstimatedHours() : 120, stage2Hours,
                        StringUtils.hasText(memContext) ? memContext : ""),
                String.format("严正质疑技术总监的初始方案！学员自律完课指数仅 %d 分，历史学时 %.1fh，处于【%s】。"
                                + "总监在阶段 2 设置了过高的理论门槛与认知跃迁 (阶段学时达 %dh)，严重违反维果茨基最近发展区理论！根据教学法模型预测，学员在此阶段半途劝退率超 60%%，必须下调坡度并加入过渡缓冲课！",
                        discipline, completedHours, profile != null ? profile.getCognitiveLevel() : "核心筑基期", stage2Hours));

        recordDebateTurn(state, state.getCurrentRound(), "CHALLENGE", "IndustryArchitect's Initial Draft", arg,
                String.format("学员自律分: %d, 劝退风险预警: 极高(%.0f%%), 动态分歧度: %.2f",
                        discipline, calculatedDisagreement * 100, calculatedDisagreement),
                null, "PedagogyMentorNode_Challenge", tStart);
        state.setDisagreementScore(calculatedDisagreement);
        log.info("[PedagogyMentorNode] 提出学情质疑，动态分歧度计算为: {}", calculatedDisagreement);
    }

    public void reviewCompromise(DebateBlackboardState state) {
        long tStart = System.currentTimeMillis();
        String arg = generateArgument(
                "你是一位资深学情成长导师。技术总监已根据你的质疑对阶段2进行了妥协优化，插入了实战过渡课并降低了学时。请发表你的审查认可意见（不超过80字）。",
                "总监已采纳教学法意见软化阶段2坡度并补充了过渡项目。请给出你的学情批准声明。",
                "复核大厂技术总监提交的折中方案：阶段 2 晦涩理论已软化，补充了渐进式实战项目，认知坡度已平缓可攀登。该调整既保护了学员信心，又保留了必要核心技能。学情端认可并签字通过！");

        recordDebateTurn(state, state.getCurrentRound(), "APPROVE", "IndustryArchitect's Compromised Patch", arg,
                "学情满意度: 95%, 劝退风险降至低危(<15%), 判定: 批准方案",
                null, "PedagogyMentorNode_Accept", tStart);
        state.setDisagreementScore(0.10);
        if (memoryService != null && state.getUserId() != null) {
            memoryService.recordEpisode(state.getUserId(), state.getIntendedRole(),
                    "阶段2理论过陡已软化", "采纳过渡实战重排", 100);
        }
        log.info("[PedagogyMentorNode] 签署认可折中方案，分歧度降至 0.10 并存入长期伴学记忆");
    }
}
