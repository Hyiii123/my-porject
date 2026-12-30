package com.zhiwen.customer.domain.interview;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 面试宝典场次记录实体（主表）。
 */
@Data
@TableName("cs_interview_bible_record")
public class InterviewBibleRecord implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String title;
    private String company;
    private String position;
    private String roundStage;
    /** 分类: real(真实面试) / mock(模拟面试) */
    private String category;
    private LocalDateTime interviewDate;
    private String tags;
    private String sourceType;

    /** 十分制总分 (0.0 ~ 10.0) */
    private BigDecimal overallScore;
    private String overallSummary;
    private LocalDateTime aiAnalyzedAt;
    private String aiModel;

    private String audioFileName;
    private String audioOriginalName;
    private String audioMimeType;
    private Long audioFileSize;
    private Integer audioDurationSeconds;
    private LocalDateTime audioUploadedAt;

    private String transcriptText;
    private String transcriptSource;
    private String notes;

    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    @TableField(exist = false)
    private List<InterviewBibleItem> items;

    @TableField(exist = false)
    private Integer itemCount;

    @TableField(exist = false)
    private Integer analyzedCount;

    @TableField(exist = false)
    private Boolean hasAudio;
}
