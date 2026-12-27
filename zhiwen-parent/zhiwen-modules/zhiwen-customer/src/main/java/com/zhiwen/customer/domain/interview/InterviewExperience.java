package com.zhiwen.customer.domain.interview;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;

/**
 * 公开面试经验档案实体（牛客网 2026 年 Java / C# 真实面经，按方向 + 作者去重）。
 */
@Data
@TableName("cs_interview_experience")
public class InterviewExperience implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String direction;
    private String subTrack;
    private String title;
    private String company;
    private String position;
    private String roundStage;
    private String authorName;
    private String authorId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate publishDate;

    private String sourcePlatform;
    private String sourceUrl;
    private String sourceId;
    private String questionsJson;
    private String summary;
    private Integer viewCount;
    private Integer likeCount;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    /** 反序列化后的面试题列表（非表字段）。 */
    @TableField(exist = false)
    private List<String> questions;

    /** 题目条数（非表字段）。 */
    @TableField(exist = false)
    private Integer questionCount;
}
