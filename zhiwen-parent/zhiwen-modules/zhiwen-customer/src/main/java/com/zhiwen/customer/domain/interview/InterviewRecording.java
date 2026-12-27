package com.zhiwen.customer.domain.interview;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 模拟面试永久录音归档实体。
 */
@Data
@TableName("cs_interview_recording")
public class InterviewRecording implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long sessionId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String title;
    private String fileName;
    private String originalName;
    private String mimeType;
    private Long fileSize;
    private Integer durationSeconds;
    private String sourceType; // mic / mixed
    private LocalDateTime createTime;
}
