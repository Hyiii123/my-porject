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
 * 用户上传面试知识题库题目实体。
 */
@Data
@TableName("cs_user_knowledge_question")
public class UserKnowledgeQuestion implements Serializable {
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long bankId;

    @JsonSerialize(using = ToStringSerializer.class)
    private Long userId;

    private String category;
    private String questionText;
    private String answerText;
    private Integer sortOrder;
    private LocalDateTime createTime;
}
