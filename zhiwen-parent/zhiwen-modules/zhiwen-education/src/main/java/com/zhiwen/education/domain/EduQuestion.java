package com.zhiwen.education.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("edu_question")
public class EduQuestion implements Serializable {
    private static final long serialVersionUID = 1L;
    @TableId(value = "id", type = IdType.INPUT) private Long id;
    private Long userId;
    private Long courseId;
    private String title;
    private String content;
    private String category;
    private Integer viewCount;
    private Integer replyCount;
    private Integer likeCount;
    private Integer hidden;
    private Integer status;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    @TableLogic(value = "0", delval = "1") private Integer delFlag;
    @Version private Integer version;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private Long chapterId;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private Long sectionId;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private String description;

    @com.baomidou.mybatisplus.annotation.TableField(exist = false)
    private Boolean anonymity;
}

