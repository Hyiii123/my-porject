package com.zhiwen.customer.domain.interview.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 考场右侧 AI 考官自由对谈请求 DTO。
 */
@Data
public class TaffyChatRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    private Long sessionId;

    @NotBlank(message = "对谈内容不能为空")
    @Size(max = 1000, message = "单次对谈内容不能超过1000字")
    private String message;

    private String currentQuestion;

    private String currentDimension;

    /** 当前考官风格标识: taffy / p7_architect / bytedance_tech / gentle_hr / standard */
    private String personaStyle;

    /** 最近若干轮对话历史，每项包含 role (candidate/taffy/user/assistant) 与 content */
    private List<Map<String, String>> history;
}
