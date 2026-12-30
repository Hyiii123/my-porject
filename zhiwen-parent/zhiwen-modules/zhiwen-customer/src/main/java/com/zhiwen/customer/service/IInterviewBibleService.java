package com.zhiwen.customer.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiwen.customer.domain.interview.InterviewBibleItem;
import com.zhiwen.customer.domain.interview.InterviewBibleRecord;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleItemRequest;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleParseRequest;
import com.zhiwen.customer.domain.interview.dto.InterviewBibleSaveRequest;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;

/**
 * 面试宝典业务服务接口。
 */
public interface IInterviewBibleService {

    record AudioResource(InterviewBibleRecord meta, Path filePath) {}

    Map<String, Object> getStats();

    IPage<InterviewBibleRecord> listMyRecords(String keyword, String company, String category, Boolean analyzedOnly, Boolean hasAudio,
                                              long pageNum, long pageSize);

    InterviewBibleRecord getRecordDetail(Long recordId);

    InterviewBibleRecord createRecord(InterviewBibleSaveRequest request);

    InterviewBibleRecord updateRecord(Long recordId, InterviewBibleSaveRequest request);

    void deleteRecord(Long recordId);

    InterviewBibleItem addItem(Long recordId, InterviewBibleItemRequest request);

    InterviewBibleItem updateItem(Long itemId, InterviewBibleItemRequest request);

    void deleteItem(Long itemId);

    InterviewBibleRecord attachAudio(Long recordId, MultipartFile file, Integer durationSeconds);

    void deleteAudio(Long recordId);

    AudioResource loadAudioForOwner(Long recordId);

    Map<String, Object> importFromAudioAndTranscript(MultipartFile audioFile,
                                                     MultipartFile transcriptFile,
                                                     String transcriptText,
                                                     String transcriptSource,
                                                     Integer durationSeconds,
                                                     String title,
                                                     String company,
                                                     String position,
                                                     String roundStage,
                                                     String category,
                                                     String interviewDate,
                                                     boolean autoAnalyze);

    InterviewBibleRecord parseTranscriptIntoRecord(Long recordId, InterviewBibleParseRequest request);

    /** 调用大模型为整场面试打总分，并为每道题打分（全部十分制 0.0~10.0）并解释好与否。 */
    InterviewBibleRecord analyzeRecord(Long recordId);

    /** 调用大模型为单道题打分（十分制 0.0~10.0）并解释答得如何，同时重算场次总分。 */
    Map<String, Object> analyzeSingleItem(Long itemId);
}
