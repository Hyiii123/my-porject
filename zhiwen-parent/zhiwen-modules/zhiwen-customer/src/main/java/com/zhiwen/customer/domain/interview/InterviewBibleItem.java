package com.zhiwen.customer.domain.interview;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 面试宝典题目与AI十分制评阅实体（子表）。
 */
@Data
@TableName("cs_interview_bible_item")
public class InterviewBibleItem implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long recordId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private Integer sortOrder;
    private String questionText;
    private String userAnswer;
    private Integer timestampSec;
    private LocalDateTime questionTime;

    /** 十分制单题打分 (0.0 ~ 10.0) */
    private BigDecimal score;
    private String verdict;
    private String aiGoodPoints;
    private String aiIssues;
    private String aiExplanation;
    private LocalDateTime aiAnalyzedAt;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
