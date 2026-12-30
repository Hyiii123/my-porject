package com.zhiwen.customer.domain.interview.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 面试宝典场次创建/编辑请求。
 */
@Data
public class InterviewBibleSaveRequest {
    private String title;
    private String company;
    private String position;
    private String roundStage;
    private LocalDateTime interviewDate;
    private String tags;
    private String sourceType;
    private String transcriptText;
    private String transcriptSource;
    private String notes;
    private List<InterviewBibleItemRequest> items;
}
