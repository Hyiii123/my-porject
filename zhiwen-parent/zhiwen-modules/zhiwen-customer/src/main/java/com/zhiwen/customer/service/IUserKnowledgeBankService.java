package com.zhiwen.customer.service;

import com.zhiwen.customer.domain.interview.UserKnowledgeBank;
import com.zhiwen.customer.domain.interview.UserKnowledgeQuestion;
import java.util.List;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户自定义面试知识题库服务接口（md / pdf / docx / txt）。
 * 八股文阶段仅从用户上传的题库抽题，彻底禁用内部题库。
 */
public interface IUserKnowledgeBankService {

    List<UserKnowledgeBank> listMyBanks();

    List<UserKnowledgeQuestion> listBankQuestions(Long bankId);

    UserKnowledgeBank uploadAndParse(MultipartFile file, String bankName);

    void deleteBank(Long bankId);

    /**
     * 校验并返回可用于本次会话八股文阶段的有效题库ID列表；若用户未上传任何题目则抛业务异常。
     */
    List<Long> resolveValidBankIdsForStart(Long userId, List<Long> requestedBankIds);

    /**
     * 严格仅从用户绑定的知识题库中抽取一道八股文题目（绝不回退至内部题库）。
     */
    UserKnowledgeQuestion pickQuestionForStage2(Long userId, String bankIdsCsv,
                                                Set<String> sessionAskedNormalized,
                                                Set<String> recentAskedNormalized,
                                                String targetJob);
}
