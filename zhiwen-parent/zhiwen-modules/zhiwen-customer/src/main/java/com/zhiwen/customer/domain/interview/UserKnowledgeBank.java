package com.zhiwen.customer.domain.interview;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

/**
 * 用户上传面试知识题库主表实体。
 */
@Data
@TableName("cs_user_knowledge_bank")
public class UserKnowledgeBank implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String bankName;
    private String fileName;
    private String fileType;
    private Integer questionCount;
    private Integer rawCharCount;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
