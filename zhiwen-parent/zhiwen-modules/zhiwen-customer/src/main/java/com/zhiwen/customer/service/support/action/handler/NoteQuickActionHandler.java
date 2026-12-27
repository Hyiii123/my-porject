package com.zhiwen.customer.service.support.action.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.customer.service.support.action.AbstractActionCardHandler;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 随堂速记与个人笔记动作处理器（支持带正文直接自动存入个人笔记本）
 */
@Component
public class NoteQuickActionHandler extends AbstractActionCardHandler {

    private static final String[] NOTE_PREFIXES = {"记一条笔记", "帮我记笔记", "给我记笔记", "做笔记", "记笔记", "写笔记"};

    public NoteQuickActionHandler(ObjectMapper objectMapper) {
        super(objectMapper);
    }

    @Override
    public boolean supports(String content, String lower) {
        return containsAny(lower, "记笔记", "做笔记", "我的笔记", "记一条笔记", "帮我记笔记", "给我记笔记", "写笔记", "查看笔记");
    }

    @Override
    public String handle(String content, String lower, Long userId, String userName) {
        String noteText = extractNoteText(content);
        boolean autoExecute = StringUtils.hasText(noteText)
                && containsAny(lower, "帮我", "给我", "记一条", "记笔记", "写笔记", "做笔记");
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("action", "note_quick");
        card.put("noteContent", noteText);
        card.put("autoExecute", autoExecute);

        StringBuilder sb = new StringBuilder();
        sb.append("📒 **随堂速记与个人技术知识库**\n\n");
        sb.append("• **私密知识空间**：笔记内容已开启个人强隔离（归属用户 ID: ").append(userId).append("），沉淀专属技术心得。\n");
        if (StringUtils.hasText(noteText)) {
            sb.append("• **识别笔记内容**：").append(noteText).append("\n");
            sb.append(autoExecute ? "\n正在自动为您存入个人笔记本，稍后可在笔记大厅随时查阅：\n\n"
                    : "\n点击下方卡片即可快速将要点存入您的笔记库，或查看历史笔记：\n\n");
        } else {
            sb.append("\n点击下方卡片即可打开您的个人笔记库，或直接输入「帮我记笔记：要点内容」让我代您速记：\n\n");
        }
        return renderCard(sb.toString(), card);
    }

    private String extractNoteText(String content) {
        if (content.contains("：")) {
            return content.substring(content.indexOf("：") + 1).trim();
        }
        if (content.contains(":")) {
            return content.substring(content.indexOf(":") + 1).trim();
        }
        for (String prefix : NOTE_PREFIXES) {
            if (content.contains(prefix)) {
                return content.substring(content.indexOf(prefix) + prefix.length()).trim();
            }
        }
        return "";
    }

    @Override
    public int getOrder() {
        return 110;
    }
}
