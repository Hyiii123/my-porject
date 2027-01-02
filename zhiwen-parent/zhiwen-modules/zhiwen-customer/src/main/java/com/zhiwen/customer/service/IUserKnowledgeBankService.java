package com.zhiwen.customer.service;

import com.zhiwen.customer.domain.interview.UserKnowledgeBank;
import com.zhiwen.customer.domain.interview.UserKnowledgeQuestion;
import java.util.List;
import java.util.Set;
import org.springframework.web.multipart.MultipartFile;

/**
 * 用户自定义面试知识题库服务接口（md / pdf / docx / txt）。
 * 可选上传：未上传/未勾选时八股文阶段默认使用系统内部知识库；勾选后八股文阶段仅从用户所选题库抽题。
 */
public interface IUserKnowledgeBankService {

    List<UserKnowledgeBank> listMyBanks();

    List<UserKnowledgeQuestion> listBankQuestions(Long bankId);

    UserKnowledgeBank uploadAndParse(MultipartFile file, String bankName);

    void deleteBank(Long bankId);

    /**
     * 校验并返回可用于本次会话八股文阶段的有效题库ID列表；
     * 若请求未指定/未勾选自建题库则返回空列表（默认使用系统内部知识库）。
     */
    List<Long> resolveValidBankIdsForStart(Long userId, List<Long> requestedBankIds);

    /**
     * 从用户绑定的知识题库中抽取一道八股文题目；若未绑定或题库已无可用题目则返回 null 交由系统内部知识库兜底。
     */
    UserKnowledgeQuestion pickQuestionForStage2(Long userId, String bankIdsCsv,
                                                Set<String> sessionAskedNormalized,
                                                Set<String> recentAskedNormalized,
                                                String targetJob);
}
