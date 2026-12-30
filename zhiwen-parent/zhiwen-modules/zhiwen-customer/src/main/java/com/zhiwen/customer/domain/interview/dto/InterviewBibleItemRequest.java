package com.zhiwen.customer.domain.interview.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 面试宝典新增/编辑单题请求。
 */
@Data
public class InterviewBibleItemRequest {
    private Long id;
    private Integer sortOrder;
    private String questionText;
    private String userAnswer;
    private Integer timestampSec;
    private LocalDateTime questionTime;
}
