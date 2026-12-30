package com.zhiwen.customer.service.support.action.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.customer.domain.interview.InterviewSession;
import com.zhiwen.customer.domain.interview.dto.StartInterviewRequest;
import com.zhiwen.customer.service.IInterviewService;
import com.zhiwen.customer.service.support.action.AbstractActionCardHandler;
import com.zhiwen.customer.service.support.semantic.SemanticIntentRouter.UserIntent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * 模拟面试开考与考场创建动作处理器
 */
@Component
public class InterviewLaunchActionHandler extends AbstractActionCardHandler {

    private static final List<Map.Entry<String, String[]>> JOB_RULES = List.of(
            Map.entry("大语言模型应用工程师", new String[]{"大模型", "llm", "ai"}),
            Map.entry("Go云原生架构师", new String[]{"go", "golang", "云原生"}),
            Map.entry("Web前端架构专家", new String[]{"前端", "vue", "react"}),
            Map.entry("大数据流批一体工程师", new String[]{"大数据", "spark", "flink"})
    );

    private static final List<Map.Entry<String, String>> COMPANY_RULES = List.of(
            Map.entry("阿里", "阿里巴巴"), Map.entry("字节", "字节跳动"),
            Map.entry("腾讯", "腾讯科技"), Map.entry("美团", "美团"), Map.entry("百度", "百度")
    );

    private final IInterviewService interviewService;

    public InterviewLaunchActionHandler(@Lazy IInterviewService interviewService, ObjectMapper objectMapper) {
        super(objectMapper);
        this.interviewService = interviewService;
    }

    @Override
    public UserIntent semanticIntent() {
        return UserIntent.INTERVIEW_MOCK;
    }

    @Override
    public boolean supports(String content, String lower) {
        return containsAny(lower, "模拟面试", "我要面试", "开一场面试", "帮我开一场面试", "面试考场",
                "开始面试", "想面试", "阿里面试", "java面试", "高并发面试")
                || (lower.contains("面试") && containsAny(lower, "开", "来一场", "开始"));
    }

    @Override
    public String handle(String content, String lower, Long userId, String userName) {
        String targetJob = JOB_RULES.stream()
                .filter(e -> containsAny(lower, e.getValue()))
                .map(Map.Entry::getKey).findFirst().orElse("Java高级开发工程师");
        String company = COMPANY_RULES.stream()
                .filter(e -> lower.contains(e.getKey()))
                .map(Map.Entry::getValue).findFirst().orElse("大厂通用");

        try {
            StartInterviewRequest req = new StartInterviewRequest();
            req.setTargetJob(targetJob);
            req.setCompanyTarget(company);
            req.setInterviewerStyle("p7_architect");
            req.setTotalTurns(20);
            InterviewSession newSession = interviewService.startSession(req);
            Long sId = newSession.getId();

            Map<String, Object> card = new LinkedHashMap<>();
            card.put("action", "interview_launch");
            card.put("sessionId", String.valueOf(sId));
            card.put("targetJob", targetJob);
            card.put("company", company);
            card.put("interviewerStyle", "p7_architect");
            card.put("roundInfo", "全真三环节 20 题 60 分钟限时架构");

            String body = "🎯 **全真 AI 模拟面试考场已为您极速就绪！**\n\n"
                    + "已为您成功开辟面向【" + company + "】的【" + targetJob + "】全真考核专场：\n"
                    + "• **考核架构**：全真三环节 20 题 60 分钟限时考核（环节一：破题自我介绍 ➔ 环节二：专属自建知识题库八股文深度考察 ➔ 环节三：真实项目上下文深度深挖连环追问）；\n"
                    + "• **考官引擎**：微软晓晓 (Xiaoxiao Neural TTS) 真实级语音朗读 + 数字人口型毫秒级音画协同；\n"
                    + "• **考场场次**：#" + sId + "，第一题考题已生成完毕。\n\n"
                    + "点击下方考场卡片，即可立即入场进入沉浸式考场开考：\n\n";
            return renderCard(body, card);
        } catch (ServiceException se) {
            String msg = se.getMessage() != null ? se.getMessage() : "开启模拟面试失败";
            if (msg.contains("知识题库") || msg.contains("内部题库")) {
                Map<String, Object> navCard = new LinkedHashMap<>();
                navCard.put("action", "page_navigator");
                navCard.put("targetRoute", "/interview/index");
                navCard.put("pageTitle", "前往全真考场上传八股知识题库");
                String guide = "📚 **开考前需先上传您的专属八股知识题库**\n\n"
                        + msg + "\n\n"
                        + "点击下方卡片前往「全真考场」上传 `.md / .pdf / .docx / .txt` 或截图（支持 RapidOCR 自动识字）后，即可一键开启【"
                        + company + " · " + targetJob + "】全真模拟面试：\n\n";
                return renderCard(guide, navCard);
            }
            log.warn("智能体自动开辟面试考场被业务规则拦截: {}", msg);
            return "⚠️ 暂时无法为您开启模拟面试：" + msg;
        } catch (Exception ex) {
            log.error("智能体自动开辟面试考场失败: {}", ex.getMessage(), ex);
            return null;
        }
    }

    @Override
    public int getOrder() {
        return 20;
    }
}
