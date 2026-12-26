package com.share.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.share.customer.domain.interview.InterviewExperience;
import org.apache.ibatis.annotations.Mapper;

/**
 * 公开面试经验档案 Mapper。
 */
@Mapper
public interface InterviewExperienceMapper extends BaseMapper<InterviewExperience> {
}
