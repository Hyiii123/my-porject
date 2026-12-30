package com.zhiwen.customer.domain.interview.dto;

import lombok.Data;

/**
 * 面试宝典文本转写一键拆题请求。
 */
@Data
public class InterviewBibleParseRequest {
    private String transcriptText;
    private String transcriptSource;
    private Boolean replaceExisting;
    private Boolean autoAnalyze;
}
