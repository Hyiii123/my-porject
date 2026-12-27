package com.zhiwen.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhiwen.customer.domain.interview.InterviewRecording;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 模拟面试永久录音 Mapper。
 */
@Mapper
public interface InterviewRecordingMapper extends BaseMapper<InterviewRecording> {
}
