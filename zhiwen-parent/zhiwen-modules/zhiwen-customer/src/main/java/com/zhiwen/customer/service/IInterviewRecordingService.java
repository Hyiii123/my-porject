package com.zhiwen.customer.service;

import com.zhiwen.customer.domain.interview.InterviewRecording;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 模拟面试永久录音存储与检索服务。
 */
public interface IInterviewRecordingService {

    record RecordingStats(int count, int totalDurationSeconds) {}

    record RecordingResource(InterviewRecording meta, Path filePath) {}

    InterviewRecording saveRecording(Long sessionId, MultipartFile file, Integer durationSeconds, String title, String sourceType);

    List<InterviewRecording> listBySession(Long sessionId);

    Map<Long, RecordingStats> getStatsBySessionIds(List<Long> sessionIds);

    Set<Long> findSessionIdsWithRecordings(List<Long> sessionIds);

    RecordingResource loadRecordingForOwner(Long recordingId);

    void deleteRecording(Long recordingId);

    void deleteBySessionIds(List<Long> sessionIds);
}
