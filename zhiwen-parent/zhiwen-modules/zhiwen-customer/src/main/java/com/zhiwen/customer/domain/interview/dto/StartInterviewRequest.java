package com.zhiwen.customer.domain.interview.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serializable;

@Data
public class StartInterviewRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "目标岗位不能为空")
    private String targetJob = "Java高级开发工程师";

    private String companyTarget = "大厂通用";

    private String interviewerStyle = "p7_architect"; // p7_architect / bytedance_tech / gentle_hr / standard

    private Integer totalTurns = 20;

    private Long resumeId;

    private Boolean enableResumeCustomization = true;

    /** 来源面试经验ID（一键复刻某公司 2026 真题场次） */
    private Long sourceExperienceId;

    /** 专项薄弱分类（从复习曲线/题库直达） */
    private String focusCategory;

    /** 定向注入的真题或自定义问题列表 */
    private java.util.List<String> customQuestions;

    /** 本场八股文阶段绑定的用户上传知识题库ID列表 */
    private java.util.List<Long> knowledgeBankIds;
}
