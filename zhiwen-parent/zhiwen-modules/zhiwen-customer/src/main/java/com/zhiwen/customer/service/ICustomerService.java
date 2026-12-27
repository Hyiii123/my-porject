package com.zhiwen.customer.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.zhiwen.customer.domain.CustomerEvaluation;
import com.zhiwen.customer.domain.CustomerFaq;
import com.zhiwen.customer.domain.CustomerKnowledge;
import com.zhiwen.customer.domain.CustomerMessage;
import com.zhiwen.customer.domain.CustomerSession;
import com.zhiwen.customer.domain.dto.*;
import com.zhiwen.customer.domain.vo.CustomerAiConfigView;
import com.zhiwen.customer.domain.vo.CustomerChatResult;
import com.zhiwen.customer.domain.vo.CustomerStatisticsVO;

import java.util.List;

/**
 * 客服与智能体核心业务接口
 */
public interface ICustomerService {

    CustomerSession createSession(CreateSessionRequest request);

    IPage<CustomerSession> listMySessions(long pageNum, long pageSize);

    IPage<CustomerSession> listMySessions(long pageNum, long pageSize, Integer status);

    void deleteMySession(Long sessionId);

    CustomerSession archiveMySession(Long sessionId, boolean archive);

    CustomerSession getMySession(Long sessionId);

    List<CustomerMessage> listMyMessages(Long sessionId);

    CustomerChatResult sendMessage(Long sessionId, String content);

    CustomerChatResult sendMessage(Long sessionId, String content, String requestApiKey, String requestModel);

    default CustomerChatResult sendMessage(Long sessionId, String content, String requestApiKey, String requestModel,
                                           String imageUrl, String imageBase64) {
        return sendMessage(sessionId, content, requestApiKey, requestModel);
    }

    CustomerEvaluation saveEvaluation(Long sessionId, EvaluationRequest request);

    List<CustomerFaq> listPublicFaq(int limit);

    List<CustomerMessage> listMessages(Long sessionId);

    IPage<CustomerKnowledge> listKnowledge(String keyword, String category, Integer status, long pageNum, long pageSize);

    CustomerKnowledge getKnowledge(Long id);

    CustomerKnowledge saveKnowledge(CustomerKnowledgeRequest request);

    void removeKnowledge(List<Long> ids);

    IPage<CustomerFaq> listFaq(String keyword, String category, Integer status, long pageNum, long pageSize);

    CustomerFaq getFaq(Long id);

    CustomerFaq saveFaq(CustomerFaqRequest request);

    void removeFaq(List<Long> ids);

    IPage<CustomerSession> listAllSessions(String keyword, Integer status, long pageNum, long pageSize);

    CustomerSession getAdminSession(Long sessionId);

    List<CustomerMessage> listAdminMessages(Long sessionId);

    CustomerChatResult recordExternalReply(Long sessionId, AiReplyRecordRequest request);

    CustomerSession closeSession(Long sessionId);

    CustomerStatisticsVO statistics();

    CustomerAiConfigView getAiConfigView();

    CustomerAiConfigView saveAiConfig(AiConfigRequest request);

    String testAi(String message);

    /**
     * 自动排查并清理超过指定天数无对话的活跃会话（全局系统级）。
     *
     * @param expireDays 超期天数（如 2 天）
     * @return 清理的会话数量
     */
    int cleanExpiredActiveSessions(int expireDays);

    /**
     * 排查并清理指定用户超过指定天数无对话的活跃会话。
     *
     * @param userId     用户 ID
     * @param expireDays 超期天数（如 2 天）
     * @return 清理的会话数量
     */
    int cleanExpiredActiveSessionsForUser(Long userId, int expireDays);
}
