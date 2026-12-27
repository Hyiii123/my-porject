package com.zhiwen.customer.service.support.action.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.domain.interview.vo.ResumeAnalysisVO;
import com.zhiwen.customer.service.IUserResumeService;
import com.zhiwen.customer.service.support.action.AbstractActionCardHandler;
import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter.UserIntent;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * 简历深度诊断与能力雷达动作处理器
 */
@Component
public class ResumeActionHandler extends AbstractActionCardHandler {

    private final IUserResumeService userResumeService;

    public ResumeActionHandler(@Lazy IUserResumeService userResumeService, ObjectMapper objectMapper) {
        super(objectMapper);
        this.userResumeService = userResumeService;
    }

    @Override
    public UserIntent semanticIntent() {
        return UserIntent.RESUME_DIAGNOSIS;
    }

    @Override
    public boolean supports(String content, String lower) {
        return containsAny(lower, "诊断简历", "我的简历", "分析简历", "看看我的简历", "简历诊断", "简历报告");
    }

    @Override
    public String handle(String content, String lower, Long userId, String userName) {
        try {
            ResumeAnalysisVO resume = userResumeService.getMyResume();
            Map<String, Object> card = new LinkedHashMap<>();
            if (resume != null && resume.getId() != null) {
                String targetJob = resume.getTargetJob() != null ? resume.getTargetJob() : "技术开发工程师";
                int matchScore = resume.getMatchScore() != null ? resume.getMatchScore() : 80;
                card.put("action", "resume_diagnose");
                card.put("resumeId", String.valueOf(resume.getId()));
                card.put("fileName", resume.getFileName());
                card.put("matchScore", matchScore);
                card.put("targetJob", targetJob);

                StringBuilder sb = new StringBuilder();
                sb.append("📄 **AI 简历深度诊断与能力雷达**\n\n");
                sb.append("已为您调取当前个人中心关联的简历档案《").append(resume.getFileName() != null ? resume.getFileName() : "我的简历").append("》：\n");
                sb.append("• **对标岗位**：").append(targetJob).append("\n");
                sb.append("• **综合契合度评分**：").append(matchScore).append(" 分\n");
                if (resume.getProjectHighlights() != null && !resume.getProjectHighlights().isEmpty()) {
                    sb.append("• **核心高光亮点**：").append(String.join("、", resume.getProjectHighlights())).append("\n");
                }
                sb.append("\n点击下方卡片即可查看完整能力六维雷达诊断，或直接针对薄弱项发起模拟面试连环追问：\n\n");
                return renderCard(sb.toString(), card);
            }
            card.put("action", "resume_upload");
            String body = "📄 **AI 简历深度诊断与职涯对标**\n\n"
                    + "检测到您当前尚未在系统中上传求职简历。上传简历后，AI 将基于真实项目与技术标签进行深度特征抽取、契合度量化与高并发/分布式实战考题连环追问。\n\n"
                    + "点击下方卡片即可前往个人中心一键上传简历：\n\n";
            return renderCard(body, card);
        } catch (Exception ex) {
            log.error("生成简历诊断卡片失败: {}", ex.getMessage(), ex);
            return null;
        }
    }

    @Override
    public int getOrder() {
        return 100;
    }
}
