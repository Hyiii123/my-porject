package com.zhiwen.customer.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.TimeUnit;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.utils.crypto.AesCryptoUtil;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.config.CustomerSessionProperties;
import com.zhiwen.customer.domain.*;
import com.zhiwen.customer.domain.dto.*;
import com.zhiwen.customer.domain.vo.CustomerAiConfigView;
import com.zhiwen.customer.domain.vo.CustomerChatResult;
import com.zhiwen.customer.domain.vo.CustomerStatisticsVO;
import com.zhiwen.customer.mapper.*;
import com.zhiwen.customer.service.AiReply;
import com.zhiwen.customer.service.CustomerAiClient;
import com.zhiwen.customer.service.ICustomerService;
import com.zhiwen.customer.service.support.CustomerActionCardAssembler;
import com.zhiwen.customer.service.support.CustomerSecurityShield;
import com.zhiwen.education.api.RemoteEducationService;
import lombok.extern.slf4j.Slf4j;
import com.alibaba.fastjson2.JSON;
import com.zhiwen.customer.mq.CustomerRocketMQConstants;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 客服与智能体核心业务实现类
 */
@Slf4j
@Service
@Primary
public class CustomerServiceImpl implements ICustomerService {

    private final Cache<String, IPage<CustomerKnowledge>> knowledgePageCache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(5, TimeUnit.SECONDS).build();
    private static final long CONFIG_ID = 1L;
    private static final int SESSION_CLOSED = 3;
    private static final int MESSAGE_USER = 1;
    private static final int MESSAGE_AI = 2;
    private static final int MESSAGE_SYSTEM = 4;

    private final CustomerKnowledgeMapper knowledgeMapper;
    private final CustomerFaqMapper faqMapper;
    private final CustomerSessionMapper sessionMapper;
    private final CustomerMessageMapper messageMapper;
    private final CustomerEvaluationMapper evaluationMapper;
    private final CustomerAiConfigMapper aiConfigMapper;
    private final CustomerAiCallLogMapper aiCallLogMapper;
    private final CustomerAiClient aiClient;
    private final CustomerAiProperties aiProperties;
    private final CustomerSessionProperties sessionProperties;
    private final RedisService redisService;
    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final RemoteEducationService remoteEducationService;
    private final CustomerSecurityShield securityShield;
    private final CustomerActionCardAssembler cardAssembler;
    private final com.zhiwen.customer.service.support.CustomerAiHelper aiHelper;
    private final com.zhiwen.customer.service.support.EmbeddingSearchClient embeddingSearchClient;

    @Autowired(required = false)
    private RocketMQTemplate rocketMQTemplate;

    @Autowired(required = false)
    private com.zhiwen.customer.service.support.CustomerTxHelper txHelper;

    public CustomerServiceImpl(
            CustomerKnowledgeMapper knowledgeMapper,
            CustomerFaqMapper faqMapper,
            CustomerSessionMapper sessionMapper,
            CustomerMessageMapper messageMapper,
            CustomerEvaluationMapper evaluationMapper,
            CustomerAiConfigMapper aiConfigMapper,
            CustomerAiCallLogMapper aiCallLogMapper,
            CustomerAiClient aiClient,
            CustomerAiProperties aiProperties,
            CustomerSessionProperties sessionProperties,
            RedisService redisService,
            ObjectMapper objectMapper,
            RestTemplate restTemplate,
            RemoteEducationService remoteEducationService,
            CustomerSecurityShield securityShield,
            CustomerActionCardAssembler cardAssembler) {
        this(knowledgeMapper, faqMapper, sessionMapper, messageMapper, evaluationMapper,
                aiConfigMapper, aiCallLogMapper, aiClient, aiProperties, sessionProperties,
                redisService, objectMapper, restTemplate, remoteEducationService, securityShield, cardAssembler,
                aiConfigMapper != null ? new com.zhiwen.customer.service.support.CustomerAiHelper(aiConfigMapper, aiClient, aiProperties) : null,
                objectMapper != null ? new com.zhiwen.customer.service.support.EmbeddingSearchClient(objectMapper) : null);
    }

    @Autowired
    public CustomerServiceImpl(
            CustomerKnowledgeMapper knowledgeMapper,
            CustomerFaqMapper faqMapper,
            CustomerSessionMapper sessionMapper,
            CustomerMessageMapper messageMapper,
            CustomerEvaluationMapper evaluationMapper,
            CustomerAiConfigMapper aiConfigMapper,
            CustomerAiCallLogMapper aiCallLogMapper,
            CustomerAiClient aiClient,
            CustomerAiProperties aiProperties,
            CustomerSessionProperties sessionProperties,
            RedisService redisService,
            ObjectMapper objectMapper,
            RestTemplate restTemplate,
            RemoteEducationService remoteEducationService,
            CustomerSecurityShield securityShield,
            CustomerActionCardAssembler cardAssembler,
            com.zhiwen.customer.service.support.CustomerAiHelper aiHelper,
            com.zhiwen.customer.service.support.EmbeddingSearchClient embeddingSearchClient) {
        this.knowledgeMapper = knowledgeMapper;
        this.faqMapper = faqMapper;
        this.sessionMapper = sessionMapper;
        this.messageMapper = messageMapper;
        this.evaluationMapper = evaluationMapper;
        this.aiConfigMapper = aiConfigMapper;
        this.aiCallLogMapper = aiCallLogMapper;
        this.aiClient = aiClient;
        this.aiProperties = aiProperties;
        this.sessionProperties = sessionProperties != null ? sessionProperties : new CustomerSessionProperties();
        this.redisService = redisService;
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplate;
        this.remoteEducationService = remoteEducationService;
        this.securityShield = securityShield;
        this.cardAssembler = cardAssembler;
        this.aiHelper = aiHelper;
        this.embeddingSearchClient = embeddingSearchClient;
    }

    @Override
    @Transactional
    public CustomerSession createSession(CreateSessionRequest request) {
        LocalDateTime now = LocalDateTime.now();
        CustomerSession session = new CustomerSession();
        session.setId(newId());
        session.setSessionNo("CS-" + now.toString().replace("-", "").replace(":", "").replace("T", "")
                + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        session.setUserId(currentUserId());
        String name = request == null ? null : request.getUserName();
        session.setUserName(StringUtils.hasText(name) ? name.trim() : currentUserName());
        session.setSource("AI客服");
        session.setStatus(0);
        session.setStartedAt(now);
        session.setUpdatedAt(now);
        session.setCreateTime(now);
        session.setUpdateTime(now);
        session.setDelFlag(0);
        session.setVersion(0);
        sessionMapper.insert(session);

        CustomerMessage welcome = newMessage(session.getId(), MESSAGE_SYSTEM, null, "智问学伴",
                "您好，我是智问学伴，可以帮您解答账号、课程、订单和学习方面的问题。", null, 0);
        messageMapper.insert(welcome);
        return session;
    }

    @Override
    public IPage<CustomerSession> listMySessions(long pageNum, long pageSize) {
        return listMySessions(pageNum, pageSize, null);
    }

    @Override
    public IPage<CustomerSession> listMySessions(long pageNum, long pageSize, Integer status) {
        Long userId = currentUserId();
        if (userId == null) {
            return new Page<>();
        }
        // 若查询活跃会话（status == null 或 status != 4），且开启自动清理开关，主动排查并清理当前用户超过指定天数无对话的活跃会话，保持列表实时干净
        boolean autoClean = sessionProperties == null || sessionProperties.isAutoCleanEnabled();
        if ((status == null || status != 4) && autoClean) {
            try {
                int expireDays = sessionProperties != null ? sessionProperties.getExpireDays() : 2;
                if (txHelper != null) {
                    txHelper.runInTxVoid(() -> cleanExpiredActiveSessionsInternal(userId, expireDays));
                } else {
                    cleanExpiredActiveSessionsInternal(userId, expireDays);
                }
            } catch (Exception e) {
                log.warn("【客服会话】为用户 {} 动态排查过期活跃会话异常: {}", userId, e.getMessage());
            }
        }
        Page<CustomerSession> page = new Page<>(safePage(pageNum), safeSize(pageSize));
        LambdaQueryWrapper<CustomerSession> wrapper = new LambdaQueryWrapper<CustomerSession>()
                .eq(CustomerSession::getUserId, userId);
        if (status != null) {
            if (status == 4) {
                wrapper.eq(CustomerSession::getStatus, 4);
            } else {
                wrapper.ne(CustomerSession::getStatus, 4);
            }
        }
        wrapper.orderByDesc(CustomerSession::getUpdatedAt).orderByDesc(CustomerSession::getId);
        return sessionMapper.selectPage(page, wrapper);
    }

    @Override
    @Transactional
    public void deleteMySession(Long sessionId) {
        CustomerSession session = getSession(sessionId);
        assertOwner(session);
        deleteSessionCascade(Collections.singletonList(sessionId));
    }

    @Override
    @Transactional
    public CustomerSession archiveMySession(Long sessionId, boolean archive) {
        CustomerSession session = getSession(sessionId);
        assertOwner(session);
        session.setStatus(archive ? 4 : 0);
        session.setUpdatedAt(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);
        return session;
    }

    @Override
    public CustomerSession getMySession(Long sessionId) {
        CustomerSession session = getSession(sessionId);
        assertOwner(session);
        enrichSession(session);
        return session;
    }

    @Override
    public List<CustomerMessage> listMyMessages(Long sessionId) {
        CustomerSession session = getMySession(sessionId);
        return listMessages(session.getId());
    }

    @Override
    public CustomerChatResult sendMessage(Long sessionId, String content) {
        return sendMessage(sessionId, content, null, null);
    }

    @Override
    public CustomerChatResult sendMessage(Long sessionId, String content, String requestApiKey, String requestModel) {
        return sendMessage(sessionId, content, requestApiKey, requestModel, null, null);
    }

    @Override
    public CustomerChatResult sendMessage(Long sessionId, String content, String requestApiKey, String requestModel,
                                          String imageUrl, String imageBase64) {
        CustomerSession session = getMySession(sessionId);
        if (SESSION_CLOSED == session.getStatus()) {
            throw new ServiceException("会话已结束，请新建会话后继续咨询");
        }
        String cleanContent = content == null ? "" : content.trim();
        String safeImageUrl = sanitizeImageUrl(imageUrl);
        String safeImageData = sanitizeImageBase64(imageBase64);
        boolean hasImage = StringUtils.hasText(safeImageUrl) || StringUtils.hasText(safeImageData);
        if (!StringUtils.hasText(cleanContent) && !hasImage) {
            throw new ServiceException("消息内容不能为空");
        }
        securityShield.enforceAskRateLimit(currentUserId());
        // 安全过滤链必须无条件前置执行（严禁携带 imageUrl/imageBase64 绕过 Prompt 注入与越权探测检测）
        // rateLimit 已在上方执行一次（覆盖纯图片无文本场景），此处传 skipRateLimit=true 防止双倍扣减
        if (StringUtils.hasText(cleanContent)) {
            securityShield.executeSecurityChain(currentUserId(), currentUserName(), cleanContent, true);
        }

        String persistedUserContent = buildPersistedUserContent(cleanContent, safeImageUrl, hasImage);
        String effectivePrompt = StringUtils.hasText(cleanContent)
                ? cleanContent
                : "请仔细识别并分析我上传的图片内容（如代码报错、题目、架构图、订单截图或界面问题），给出清晰实用的解答与操作建议。";

        // 先校验并解析用户自定义 AI 配置，防止非法 apiKey/model 报错前残留孤儿用户消息
        CustomerAiConfig config = effectiveAiConfig();
        CustomerAiConfig requestConfig = requestConfig(config, requestApiKey, requestModel);

        // 过滤外部写入的伪造回复记录，严禁进入大模型上下文造成间接 Prompt 注入
        List<CustomerMessage> history = listMessages(session.getId()).stream()
                .filter(m -> !"external-record".equalsIgnoreCase(m.getAiModel()))
                .toList();
        LocalDateTime now = LocalDateTime.now();
        CustomerMessage userMessage = newMessage(session.getId(), MESSAGE_USER, currentUserId(), currentUserName(),
                persistedUserContent, null, 0);
        userMessage.setCreateTime(now);
        messageMapper.insert(userMessage);
        long start = System.currentTimeMillis();
        AiReply remoteReply = null;
        boolean isAgentDeliberation = false;
        String answer = null;
        String aiModelUsed = null;
        boolean fallback = false;

        // 1. 优先尝试智能体自主操作意图识别与执行（纯图文识图场景跳过机械卡片拦截，直通多模态大模型）
        if (!hasImage) {
            String actionReply = cardAssembler.tryDispatchAgentAction(cleanContent, currentUserId(), currentUserName());
            if (StringUtils.hasText(actionReply)) {
                answer = actionReply;
                isAgentDeliberation = true;
                aiModelUsed = "agent-copilot-action";
            }

            // 2. 尝试多智能体协同导学意图识别与跨微服务推演分发
            if (!isAgentDeliberation && cardAssembler.isAgentDeliberationIntent(cleanContent)) {
                String targetRole = cardAssembler.extractTargetRole(cleanContent);
                Integer difficulty = cardAssembler.extractTargetDifficulty(cleanContent);
                try {
                    AjaxResult agentRes = remoteEducationService.orchestrateAgentRecommend(currentUserId(), targetRole, 4, difficulty, SecurityConstants.INNER);
                    if (agentRes != null && agentRes.isSuccess() && agentRes.get("data") != null) {
                        answer = cardAssembler.formatAgentDeliberationReply(targetRole, agentRes.get("data"));
                        if (StringUtils.hasText(answer)) {
                            isAgentDeliberation = true;
                            aiModelUsed = "multi-agent-cluster";
                        }
                    }
                } catch (Exception ex) {
                    log.warn("调度教育多智能体推演异常，自动降级至通用大模型/FAQ: {}", ex.getMessage());
                }
            }
        }

        // 3. 标准 AI 客服 / 多模态识图 / FAQ 知识库答疑
        if (!isAgentDeliberation) {
            if (hasImage) {
                String visionPayload = StringUtils.hasText(safeImageData) ? safeImageData : safeImageUrl;
                remoteReply = aiClient.askWithImage(requestConfig, history, effectivePrompt, visionPayload, requestApiKey);
            } else {
                remoteReply = aiClient.ask(requestConfig, history, effectivePrompt, requestApiKey);
            }
            fallback = remoteReply == null || !StringUtils.hasText(remoteReply.getContent());
            if (fallback) {
                answer = hasImage
                        ? "已收到您上传的图片 📷。当前多模态识图通道暂时繁忙，若图片为代码报错或知识点截图，欢迎补充几句关键报错文字，我可立刻结合知识库为您深度排查！"
                        : findLocalAnswer(effectivePrompt);
            } else {
                answer = remoteReply.getContent();
            }
            aiModelUsed = fallback ? "local-knowledge" : (hasImage ? remoteReply.getModel() + "-vision" : remoteReply.getModel());
        }

        CustomerMessage reply = newMessage(session.getId(), MESSAGE_AI, null, "智问学伴", answer,
                aiModelUsed, isAgentDeliberation ? 0 : (fallback ? 1 : 0));
        reply.setTokenUsage(fallback ? null : (remoteReply != null ? remoteReply.getTokenUsage() : 380));
        reply.setCreateTime(LocalDateTime.now());
        messageMapper.insert(reply);

        session.setStatus(0);
        session.setLastMessage(formatLastMessagePreview(hasImage && !StringUtils.hasText(cleanContent) ? "[图片咨询] " + answer : answer));
        session.setUpdatedAt(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);

        CustomerAiCallLog callLog = new CustomerAiCallLog();
        callLog.setId(newId());
        callLog.setRequestNo("AI-" + UUID.randomUUID().toString().replace("-", ""));
        callLog.setSessionId(session.getId());
        callLog.setProvider(isAgentDeliberation ? "multi-agent" : (requestConfig == null ? "pixel" : requestConfig.getProvider()));
        callLog.setModel(aiModelUsed);
        callLog.setLatencyMs((int) Math.min(System.currentTimeMillis() - start, Integer.MAX_VALUE));
        callLog.setResultStatus(fallback ? 3 : 1);
        if (fallback) {
            callLog.setErrorCode("AI_FALLBACK");
            callLog.setErrorMessage("第三方 AI 未启用、未配置 Key 或调用失败，已使用本地知识库回答");
        }
        callLog.setCreateTime(LocalDateTime.now());
        callLog.setUpdateTime(LocalDateTime.now());
        aiCallLogMapper.insert(callLog);

        session.setMessages(listMessages(session.getId()));
        return new CustomerChatResult(session, reply);
    }

    private String sanitizeImageUrl(String imageUrl) {
        if (!StringUtils.hasText(imageUrl)) {
            return null;
        }
        String trimmed = imageUrl.trim();
        if (trimmed.contains("]") || trimmed.contains("\n") || trimmed.contains("\r") || trimmed.contains("\"")) {
            return null;
        }
        if (trimmed.startsWith("/file/") || trimmed.startsWith("/ms/") || trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
            return trimmed;
        }
        return null;
    }

    private String sanitizeImageBase64(String imageBase64) {
        if (!StringUtils.hasText(imageBase64)) {
            return null;
        }
        String trimmed = imageBase64.trim();
        if (trimmed.matches("^data:image/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=\\r\\n]+$")) {
            return trimmed;
        }
        return null;
    }

    private String buildPersistedUserContent(String cleanContent, String safeImageUrl, boolean hasImage) {
        if (!hasImage) {
            return cleanContent;
        }
        String prefix = StringUtils.hasText(safeImageUrl) ? "[IMG_ATTACHMENT:" + safeImageUrl + "]" : "[图片消息]";
        return StringUtils.hasText(cleanContent) ? prefix + "\n" + cleanContent : prefix;
    }

    private CustomerAiConfig requestConfig(CustomerAiConfig base, String requestApiKey, String requestModel) {
        CustomerAiConfig value = new CustomerAiConfig();
        value.setProvider(base == null ? "pixel" : base.getProvider());
        value.setBaseUrl(base == null ? aiProperties.getBaseUrl() : base.getBaseUrl());
        value.setEndpointPath(base == null ? aiProperties.getEndpointPath() : base.getEndpointPath());
        value.setModel(base == null ? aiProperties.getModel() : base.getModel());
        value.setEnabled(base == null ? 0 : base.getEnabled());
        value.setTimeoutMs(base == null ? aiProperties.getTimeoutMs() : base.getTimeoutMs());
        value.setMaxRetries(base == null ? aiProperties.getMaxRetries() : base.getMaxRetries());
        value.setSystemPrompt(base == null ? aiProperties.getSystemPrompt() : base.getSystemPrompt());
        value.setApiKeyCiphertext(base == null ? null : base.getApiKeyCiphertext());

        if (StringUtils.hasText(requestApiKey)) {
            // 先归一化再判断：严禁 "Bearer \u3000" / "Bearer   " 绕过管理员关闭开关并回退盗刷平台付费 Key
            String normalizedUserKey = com.zhiwen.common.core.utils.AiResilienceExecutor.normalizeBearerSecret(requestApiKey);
            if (!StringUtils.hasText(normalizedUserKey) || normalizedUserKey.length() < 8) {
                throw new ServiceException("自定义 API Key 格式无效", 400);
            }
            value.setEnabled(1);
            if (StringUtils.hasText(requestModel)) {
                String rm = requestModel.trim();
                if (!rm.matches("^[A-Za-z0-9._:/-]{1,64}$")) {
                    throw new ServiceException("非法的模型名称", 400);
                }
                value.setModel(rm);
            }
        }
        return value;
    }

    @Override
    @Transactional
    public CustomerEvaluation saveEvaluation(Long sessionId, EvaluationRequest request) {
        CustomerSession session = getMySession(sessionId);
        if (request == null || request.getScore() == null) {
            throw new ServiceException("评分不能为空");
        }
        CustomerEvaluation evaluation = evaluationMapper.selectOne(new LambdaQueryWrapper<CustomerEvaluation>()
                .eq(CustomerEvaluation::getSessionId, session.getId()));
        boolean isNewEvaluation = evaluation == null;
        if (evaluation == null) {
            evaluation = new CustomerEvaluation();
            evaluation.setId(newId());
            evaluation.setSessionId(session.getId());
            evaluation.setCreateTime(LocalDateTime.now());
        }
        evaluation.setScore(request.getScore());
        try {
            evaluation.setTagsJson(request.getTags() == null ? "[]" : objectMapper.writeValueAsString(request.getTags()));
        } catch (Exception ex) {
            throw new ServiceException("评价标签格式不正确");
        }
        evaluation.setComment(request.getComment());
        evaluation.setUpdateTime(LocalDateTime.now());
        if (evaluation.getCreateTime() == null) {
            evaluation.setCreateTime(LocalDateTime.now());
        }
        if (isNewEvaluation) {
            evaluationMapper.insert(evaluation);
        } else {
            evaluationMapper.updateById(evaluation);
        }
        session.setSatisfactionScore(request.getScore());
        session.setStatus(SESSION_CLOSED);
        session.setClosedAt(LocalDateTime.now());
        session.setUpdatedAt(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);
        return evaluation;
    }

    @Override
    public List<CustomerFaq> listPublicFaq(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 100);
        String cacheKey = CustomerSecurityShield.FAQ_CACHE_PREFIX + safeLimit;
        try {
            List<CustomerFaq> cached = redisService.getCacheObject(cacheKey);
            if (cached != null) {
                return cached;
            }
        } catch (RuntimeException ignored) {
        }
        List<CustomerFaq> result = faqMapper.selectList(new LambdaQueryWrapper<CustomerFaq>()
                .eq(CustomerFaq::getEnabled, 1)
                .orderByAsc(CustomerFaq::getSortNum)
                .orderByAsc(CustomerFaq::getId)
                .last("limit " + safeLimit));
        try {
            redisService.setCacheObject(cacheKey, result, 5L, TimeUnit.MINUTES);
        } catch (RuntimeException ignored) {
        }
        return result;
    }

    @Override
    public List<CustomerMessage> listMessages(Long sessionId) {
        return messageMapper.selectList(new LambdaQueryWrapper<CustomerMessage>()
                .eq(CustomerMessage::getSessionId, sessionId)
                .orderByAsc(CustomerMessage::getCreateTime)
                .orderByAsc(CustomerMessage::getId));
    }

    @Override
    public IPage<CustomerKnowledge> listKnowledge(String keyword, String category, Integer status,
            long pageNum, long pageSize) {
        String cacheKey = String.format("%s:%s:%s:%d:%d", keyword, category, status, pageNum, pageSize);
        IPage<CustomerKnowledge> cached = knowledgePageCache.getIfPresent(cacheKey);
        if (cached != null) return cached;
        Page<CustomerKnowledge> page = new Page<>(safePage(pageNum), safeSize(pageSize));
        LambdaQueryWrapper<CustomerKnowledge> wrapper = new LambdaQueryWrapper<CustomerKnowledge>()
                .like(StringUtils.hasText(keyword), CustomerKnowledge::getQuestion, keyword)
                .eq(StringUtils.hasText(category), CustomerKnowledge::getCategory, category)
                .eq(status != null, CustomerKnowledge::getStatus, status)
                .orderByDesc(CustomerKnowledge::getUpdateTime)
                .orderByDesc(CustomerKnowledge::getId);
        IPage<CustomerKnowledge> result = knowledgeMapper.selectPage(page, wrapper);
        knowledgePageCache.put(cacheKey, result);
        return result;
    }

    @Override
    public CustomerKnowledge getKnowledge(Long id) {
        CustomerKnowledge value = knowledgeMapper.selectById(id);
        if (value == null) {
            throw new ServiceException("知识库条目不存在");
        }
        return value;
    }

    @Override
    @Transactional
    public CustomerKnowledge saveKnowledge(CustomerKnowledgeRequest request) {
        CustomerKnowledge value = request == null || request.getId() == null
                ? new CustomerKnowledge() : getKnowledge(request.getId());
        LocalDateTime now = LocalDateTime.now();
        value.setQuestion(request.getQuestion() != null ? request.getQuestion().trim() : "");
        value.setAnswer(request.getAnswer() != null ? request.getAnswer().trim() : "");
        value.setKeywords(request.getKeywords());
        value.setCategory(request.getCategory() != null ? request.getCategory().trim() : "通用");
        value.setStatus(request.getStatus() == null ? 1 : request.getStatus());
        value.setUpdateBy(currentUserId());
        value.setUpdateTime(now);
        boolean isNew = value.getId() == null;
        if (isNew) {
            value.setId(newId());
            value.setCreateBy(currentUserId());
            value.setCreateTime(now);
            value.setDelFlag(0);
            value.setVersion(0);
            value.setHitCount(0);
            knowledgeMapper.insert(value);
            knowledgePageCache.invalidateAll();
            Long savedId = value.getId();
            String savedQ = value.getQuestion();
            String savedCat = value.getCategory();
            runAfterCommit(() -> sendKnowledgeSyncMessage("INSERT", savedId, savedQ, savedCat));
        } else {
            knowledgeMapper.updateById(value);
            knowledgePageCache.invalidateAll();
            Long savedId = value.getId();
            String savedQ = value.getQuestion();
            String savedCat = value.getCategory();
            runAfterCommit(() -> sendKnowledgeSyncMessage("UPDATE", savedId, savedQ, savedCat));
        }
        return value;
    }

    @Override
    @Transactional
    public void removeKnowledge(List<Long> ids) {
        if (ids != null) {
            List<Long> validIds = ids.stream().filter(Objects::nonNull).toList();
            validIds.forEach(knowledgeMapper::deleteById);
            knowledgePageCache.invalidateAll();
            if (!validIds.isEmpty()) {
                runAfterCommit(() -> validIds.forEach(id -> sendKnowledgeSyncMessage("DELETE", id, null, null)));
            }
        }
    }

    private void runAfterCommit(Runnable action) {
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    });
        } else {
            action.run();
        }
    }

    private void sendKnowledgeSyncMessage(String action, Long knowledgeId, String question, String category) {
        if (rocketMQTemplate == null) {
            log.warn("RocketMQTemplate not available, skipping knowledge sync message for knowledgeId {}", knowledgeId);
            return;
        }
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("action", action);
            payload.put("knowledgeId", knowledgeId);
            payload.put("question", question);
            payload.put("category", category);
            payload.put("timestamp", System.currentTimeMillis());

            rocketMQTemplate.syncSend(
                CustomerRocketMQConstants.CUSTOMER_KNOWLEDGE_SYNC_TOPIC,
                MessageBuilder.withPayload(JSON.toJSONString(payload)).build(),
                3000
            );
            log.info("【RocketMQ】成功发送知识库异步同步消息, action={}, knowledgeId={}", action, knowledgeId);
        } catch (Exception e) {
            log.error("【RocketMQ】发送知识库异步同步消息失败, action={}, knowledgeId={}", action, knowledgeId, e);
        }
    }

    @Override
    public IPage<CustomerFaq> listFaq(String keyword, String category, Integer status, long pageNum, long pageSize) {
        Page<CustomerFaq> page = new Page<>(safePage(pageNum), safeSize(pageSize));
        LambdaQueryWrapper<CustomerFaq> wrapper = new LambdaQueryWrapper<CustomerFaq>()
                .like(StringUtils.hasText(keyword), CustomerFaq::getQuestion, keyword)
                .eq(StringUtils.hasText(category), CustomerFaq::getCategory, category)
                .eq(status != null, CustomerFaq::getEnabled, status)
                .orderByAsc(CustomerFaq::getSortNum)
                .orderByAsc(CustomerFaq::getId);
        return faqMapper.selectPage(page, wrapper);
    }

    @Override
    public CustomerFaq getFaq(Long id) {
        CustomerFaq value = faqMapper.selectById(id);
        if (value == null) {
            throw new ServiceException("常见问题不存在");
        }
        return value;
    }

    @Override
    @Transactional
    public CustomerFaq saveFaq(CustomerFaqRequest request) {
        CustomerFaq value = request == null || request.getId() == null ? new CustomerFaq() : getFaq(request.getId());
        LocalDateTime now = LocalDateTime.now();
        value.setQuestion(request.getQuestion() != null ? request.getQuestion().trim() : "");
        value.setAnswer(request.getAnswer() != null ? request.getAnswer().trim() : "");
        value.setCategory(request.getCategory() != null ? request.getCategory().trim() : "通用");
        value.setEnabled(request.getEnabled() == null ? 1 : request.getEnabled());
        value.setSortNum(request.getSortNum() == null ? 0 : request.getSortNum());
        value.setUpdateBy(currentUserId());
        value.setUpdateTime(now);
        if (value.getId() == null) {
            value.setId(newId());
            value.setCreateBy(currentUserId());
            value.setCreateTime(now);
            value.setDelFlag(0);
            value.setVersion(0);
            value.setHitCount(0);
            faqMapper.insert(value);
        } else {
            faqMapper.updateById(value);
        }
        securityShield.evictFaqCache();
        return value;
    }

    @Override
    @Transactional
    public void removeFaq(List<Long> ids) {
        if (ids != null) {
            ids.stream().filter(Objects::nonNull).forEach(faqMapper::deleteById);
        }
        securityShield.evictFaqCache();
    }

    @Override
    public IPage<CustomerSession> listAllSessions(String keyword, Integer status, long pageNum, long pageSize) {
        Page<CustomerSession> page = new Page<>(safePage(pageNum), safeSize(pageSize));
        LambdaQueryWrapper<CustomerSession> wrapper = new LambdaQueryWrapper<CustomerSession>()
                .eq(status != null, CustomerSession::getStatus, status)
                .orderByDesc(CustomerSession::getUpdatedAt)
                .orderByDesc(CustomerSession::getId);
        if (StringUtils.hasText(keyword)) {
            wrapper.and(item -> item.like(CustomerSession::getSessionNo, keyword)
                    .or().like(CustomerSession::getUserName, keyword)
                    .or().like(CustomerSession::getLastMessage, keyword));
        }
        return sessionMapper.selectPage(page, wrapper);
    }

    @Override
    public CustomerSession getAdminSession(Long sessionId) {
        CustomerSession session = getSession(sessionId);
        enrichSession(session);
        return session;
    }

    @Override
    public List<CustomerMessage> listAdminMessages(Long sessionId) {
        getAdminSession(sessionId);
        return listMessages(sessionId);
    }

    @Override
    @Transactional
    public CustomerChatResult recordExternalReply(Long sessionId, AiReplyRecordRequest request) {
        CustomerSession session = sessionId == null ? createSession(new CreateSessionRequest()) : getMySession(sessionId);
        if (SESSION_CLOSED == session.getStatus()) {
            throw new ServiceException("会话已结束，请新建会话后继续咨询");
        }
        String question = request == null || request.getQuestion() == null ? "" : request.getQuestion().trim();
        String answer = request == null || request.getAnswer() == null ? "" : request.getAnswer().trim();
        if (!StringUtils.hasText(question) || !StringUtils.hasText(answer)) {
            throw new ServiceException("问题和 AI 回复不能为空");
        }
        securityShield.enforceAskRateLimit(currentUserId());
        LocalDateTime now = LocalDateTime.now();
        CustomerMessage userMessage = newMessage(session.getId(), MESSAGE_USER, currentUserId(), currentUserName(), question, null, 0);
        userMessage.setCreateTime(now);
        messageMapper.insert(userMessage);
        CustomerMessage reply = newMessage(session.getId(), MESSAGE_AI, null, "智问学伴", answer, "external-record", 0);
        reply.setCreateTime(LocalDateTime.now());
        messageMapper.insert(reply);
        session.setStatus(0);
        session.setLastMessage(formatLastMessagePreview(answer));
        session.setUpdatedAt(LocalDateTime.now());
        session.setUpdateTime(LocalDateTime.now());
        sessionMapper.updateById(session);
        session.setMessages(listMessages(session.getId()));
        return new CustomerChatResult(session, reply);
    }

    @Override
    @Transactional
    public CustomerSession closeSession(Long sessionId) {
        CustomerSession session = getAdminSession(sessionId);
        if (SESSION_CLOSED != session.getStatus()) {
            session.setStatus(SESSION_CLOSED);
            session.setClosedAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            session.setUpdateTime(LocalDateTime.now());
            sessionMapper.updateById(session);
        }
        return session;
    }

    @Override
    public CustomerStatisticsVO statistics() {
        String cacheKey = "customer:stats:overview";
        try {
            CustomerStatisticsVO cached = redisService.getCacheObject(cacheKey);
            if (cached != null) {
                return cached;
            }
        } catch (Exception ignored) {}
        LocalDateTime dayStart = LocalDate.now().atStartOfDay();
        CustomerStatisticsVO value = new CustomerStatisticsVO();
        value.setTotalSessions(sessionMapper.selectCount(new LambdaQueryWrapper<>()));
        value.setActiveSessions(sessionMapper.selectCount(new LambdaQueryWrapper<CustomerSession>()
                .ne(CustomerSession::getStatus, SESSION_CLOSED)));
        value.setTodaySessions(sessionMapper.selectCount(new LambdaQueryWrapper<CustomerSession>()
                .ge(CustomerSession::getCreateTime, dayStart)));
        value.setTotalMessages(messageMapper.selectCount(new LambdaQueryWrapper<>()));
        value.setAiMessages(messageMapper.selectCount(new LambdaQueryWrapper<CustomerMessage>()
                .eq(CustomerMessage::getMessageType, MESSAGE_AI)));
        value.setFallbackMessages(messageMapper.selectCount(new LambdaQueryWrapper<CustomerMessage>()
                .eq(CustomerMessage::getMessageType, MESSAGE_AI)
                .eq(CustomerMessage::getIsFallback, 1)));
        value.setKnowledgeCount(knowledgeMapper.selectCount(new LambdaQueryWrapper<>()));
        value.setFaqCount(faqMapper.selectCount(new LambdaQueryWrapper<CustomerFaq>()
                .eq(CustomerFaq::getEnabled, 1)));
        double average = 0.0;
        try {
            List<Map<String, Object>> avgRows = evaluationMapper.selectMaps(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<CustomerEvaluation>()
                            .select("AVG(score) AS avg_score")
                            .isNotNull("score"));
            if (avgRows != null && !avgRows.isEmpty() && avgRows.get(0) != null && avgRows.get(0).get("avg_score") instanceof Number n) {
                average = n.doubleValue();
            }
        } catch (Exception ex) {
            log.warn("统计评价均分失败: {}", ex.getMessage());
        }
        value.setAverageScore(BigDecimal.valueOf(average).setScale(2, RoundingMode.HALF_UP));
        long totalSessions = value.getTotalSessions() == null ? 0 : value.getTotalSessions();
        value.setAiResolved(sessionMapper.selectCount(new LambdaQueryWrapper<CustomerSession>()
                .eq(CustomerSession::getStatus, SESSION_CLOSED)));
        value.setSatisfactionRate((int) Math.round(average * 20));
        value.setAverageMessages(totalSessions == 0 ? 0 : (int) Math.round((double) value.getTotalMessages() / totalSessions));
        value.setTopQuestions(topQuestions());
        value.setTrend(trend());
        try {
            redisService.setCacheObject(cacheKey, value, 60L, TimeUnit.SECONDS);
        } catch (Exception ignored) {}
        return value;
    }

    @Override
    public CustomerAiConfigView getAiConfigView() {
        CustomerAiConfig config = effectiveAiConfig();
        CustomerAiConfigView view = new CustomerAiConfigView();
        view.setId(config.getId());
        view.setProvider(config.getProvider());
        view.setBaseUrl(config.getBaseUrl());
        view.setEndpointPath(config.getEndpointPath());
        view.setModel(config.getModel());
        view.setEnabled(config.getEnabled());
        view.setTimeoutMs(config.getTimeoutMs());
        view.setMaxRetries(config.getMaxRetries());
        view.setSystemPrompt(config.getSystemPrompt());
        view.setApiKeyConfigured(StringUtils.hasText(securityShield.resolveSecret()));
        return view;
    }

    @Override
    @Transactional
    public CustomerAiConfigView saveAiConfig(AiConfigRequest request) {
        securityShield.validatePixelAddress(request.getBaseUrl(), request.getEndpointPath());
        CustomerAiConfig config = effectiveAiConfig();
        boolean isNew = false;
        if (config == null || config.getId() == null || aiConfigMapper.selectById(config.getId()) == null) {
            config = new CustomerAiConfig();
            config.setId(CONFIG_ID);
            config.setProvider("pixel");
            config.setCreateTime(LocalDateTime.now());
            config.setCreateBy(currentUserId());
            config.setVersion(0);
            isNew = true;
        }
        config.setProvider("pixel");
        config.setBaseUrl(request.getBaseUrl().trim());
        config.setEndpointPath(request.getEndpointPath().trim().startsWith("/")
                ? request.getEndpointPath().trim() : "/" + request.getEndpointPath().trim());
        config.setModel(request.getModel().trim());
        config.setEnabled(request.getEnabled() == null ? 0 : request.getEnabled());
        config.setTimeoutMs(request.getTimeoutMs() == null ? 30000 : request.getTimeoutMs());
        config.setMaxRetries(request.getMaxRetries() == null ? 1 : request.getMaxRetries());
        config.setSystemPrompt(request.getSystemPrompt());
        config.setUpdateBy(currentUserId());
        config.setUpdateTime(LocalDateTime.now());
        if (StringUtils.hasText(request.getApiKey())) {
            String cleanKey = request.getApiKey().trim();
            config.setApiKeyCiphertext(AesCryptoUtil.encrypt(cleanKey));
            redisService.setCacheObject(CustomerSecurityShield.SECRET_KEY, cleanKey);
        }
        if (config.getCreateTime() == null) {
            config.setCreateTime(LocalDateTime.now());
        }
        if (isNew) {
            aiConfigMapper.insert(config);
        } else {
            aiConfigMapper.updateById(config);
        }
        return getAiConfigView();
    }

    @Override
    public String testAi(String message) {
        CustomerAiConfig config = effectiveAiConfig();
        if (config == null || !Integer.valueOf(1).equals(config.getEnabled())) {
            throw new ServiceException("请先启用第三方 Pixel AI");
        }
        AiReply reply = aiClient.ask(config, Collections.emptyList(), message);
        if (reply == null || !StringUtils.hasText(reply.getContent())) {
            throw new ServiceException("第三方 AI 调用失败，请检查 API 地址、接口路径和 API Key");
        }
        return reply.getContent();
    }

    private CustomerSession getSession(Long sessionId) {
        if (sessionId == null) {
            throw new ServiceException("会话编号不能为空");
        }
        CustomerSession session = sessionMapper.selectById(sessionId);
        if (session == null) {
            throw new ServiceException("客服会话不存在");
        }
        return session;
    }

    private void enrichSession(CustomerSession session) {
        session.setMessages(listMessages(session.getId()));
        CustomerEvaluation evaluation = evaluationMapper.selectOne(new LambdaQueryWrapper<CustomerEvaluation>()
                .eq(CustomerEvaluation::getSessionId, session.getId()));
        if (evaluation != null && StringUtils.hasText(evaluation.getTagsJson())) {
            try {
                evaluation.setTags(objectMapper.readValue(evaluation.getTagsJson(),
                        objectMapper.getTypeFactory().constructCollectionType(List.class, String.class)));
            } catch (Exception ignored) {
                evaluation.setTags(Collections.emptyList());
            }
        }
        session.setEvaluation(evaluation);
    }

    private List<CustomerStatisticsVO.TopQuestion> topQuestions() {
        Map<String, Long> counts = new HashMap<>();
        messageMapper.selectList(new LambdaQueryWrapper<CustomerMessage>()
                .eq(CustomerMessage::getMessageType, MESSAGE_USER)
                .orderByDesc(CustomerMessage::getCreateTime)
                .last("limit 500"))
                .forEach(item -> {
                    String question = item.getContent() == null ? "" : item.getContent().trim();
                    if (StringUtils.hasText(question)) counts.merge(question, 1L, Long::sum);
                });
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .limit(5)
                .map(item -> new CustomerStatisticsVO.TopQuestion(item.getKey(), item.getValue()))
                .toList();
    }

    private List<CustomerStatisticsVO.TrendItem> trend() {
        List<CustomerStatisticsVO.TrendItem> result = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (int offset = 4; offset >= 0; offset--) {
            LocalDate date = today.minusDays(offset);
            LocalDateTime start = date.atStartOfDay();
            LocalDateTime end = date.plusDays(1).atStartOfDay();
            long sessions = sessionMapper.selectCount(new LambdaQueryWrapper<CustomerSession>()
                    .ge(CustomerSession::getCreateTime, start).lt(CustomerSession::getCreateTime, end));
            long resolved = sessionMapper.selectCount(new LambdaQueryWrapper<CustomerSession>()
                    .eq(CustomerSession::getStatus, SESSION_CLOSED)
                    .ge(CustomerSession::getUpdateTime, start).lt(CustomerSession::getUpdateTime, end));
            result.add(new CustomerStatisticsVO.TrendItem(date.toString().substring(5), sessions, resolved));
        }
        return result;
    }

    private void assertOwner(CustomerSession session) {
        Long userId = currentUserId();
        if (userId == null || (!SecurityUtils.isAdmin(userId) && !Objects.equals(userId, session.getUserId()))) {
            throw new ServiceException("无权访问该客服会话");
        }
    }

    private CustomerMessage newMessage(Long sessionId, int type, Long senderId, String senderName,
            String content, String model, int fallback) {
        CustomerMessage message = new CustomerMessage();
        message.setId(newId());
        message.setSessionId(sessionId);
        message.setMessageType(type);
        message.setSenderId(senderId);
        message.setSenderName(senderName);
        message.setContent(content);
        message.setAiModel(model);
        message.setIsFallback(fallback);
        message.setCreateTime(LocalDateTime.now());
        return message;
    }

    private String findLocalAnswer(String input) {
        String semanticAnswer = findSemanticAnswer(input);
        if (StringUtils.hasText(semanticAnswer)) {
            return semanticAnswer;
        }

        String normalized = normalize(input);
        LocalAnswer best = null;
        List<CustomerFaq> faqs = faqMapper.selectList(new LambdaQueryWrapper<CustomerFaq>()
                .eq(CustomerFaq::getEnabled, 1).orderByAsc(CustomerFaq::getSortNum).orderByAsc(CustomerFaq::getId).last("limit 200"));
        for (CustomerFaq faq : faqs) {
            int score = matchScore(normalized, faq.getQuestion(), null);
            if (score > 0 && (best == null || score > best.score)) {
                best = new LocalAnswer(score, faq.getAnswer(), faq.getId(), true);
            }
        }
        List<CustomerKnowledge> knowledge = knowledgeMapper.selectList(new LambdaQueryWrapper<CustomerKnowledge>()
                .eq(CustomerKnowledge::getStatus, 1).orderByDesc(CustomerKnowledge::getUpdateTime).orderByDesc(CustomerKnowledge::getId).last("limit 2000"));
        for (CustomerKnowledge item : knowledge) {
            int score = matchScore(normalized, item.getQuestion(), item.getKeywords());
            if (score > 0 && (best == null || score > best.score)) {
                best = new LocalAnswer(score, item.getAnswer(), item.getId(), false);
            }
        }
        if (best != null) {
            if (best.faq) {
                CustomerFaq faq = faqMapper.selectById(best.id);
                if (faq != null) {
                    faq.setHitCount((faq.getHitCount() == null ? 0 : faq.getHitCount()) + 1);
                    faqMapper.updateById(faq);
                }
            } else {
                CustomerKnowledge item = knowledgeMapper.selectById(best.id);
                if (item != null) {
                    item.setHitCount((item.getHitCount() == null ? 0 : item.getHitCount()) + 1);
                    knowledgeMapper.updateById(item);
                }
            }
            return best.answer;
        }
        return "抱歉，我暂时没有在知识库中找到完全匹配的答案。你可以换一种说法描述问题，或留下具体的课程、订单和账号信息，我会继续帮你排查。";
    }

    private String findSemanticAnswer(String input) {
        if (embeddingSearchClient == null) {
            return null;
        }
        com.zhiwen.customer.service.support.EmbeddingSearchClient.SearchHit hit =
                embeddingSearchClient.searchTopHit(input, 0.70);
        if (hit == null) {
            return null;
        }
        try {
            if (hit.id() > 0) {
                CustomerKnowledge item = knowledgeMapper.selectById(hit.id());
                if (item != null) {
                    item.setHitCount((item.getHitCount() == null ? 0 : item.getHitCount()) + 1);
                    knowledgeMapper.updateById(item);
                }
            }
        } catch (Exception ignored) {
        }
        return hit.answer();
    }

    private String formatLastMessagePreview(String answer) {
        if (!StringUtils.hasText(answer)) {
            return "";
        }
        String trimmed = answer.trim();
        return trimmed.length() > 500 ? trimmed.substring(0, 497) + "..." : trimmed;
    }

    private int matchScore(String normalizedInput, String question, String keywords) {
        if (!StringUtils.hasText(normalizedInput)) {
            return 0;
        }
        int score = 0;
        String normalizedQuestion = normalize(question);
        if (normalizedInput.contains(normalizedQuestion) || normalizedQuestion.contains(normalizedInput)) {
            score += 10;
        }
        if (StringUtils.hasText(keywords)) {
            for (String keyword : keywords.split("[,，、;；\\s]+")) {
                String normalizedKeyword = normalize(keyword);
                if (normalizedKeyword.length() >= 2 && normalizedInput.contains(normalizedKeyword)) {
                    score += 3;
                }
            }
        }
        return score;
    }

    private String normalize(String text) {
        return text == null ? "" : text.toLowerCase()
                .replaceAll("[\\p{Punct}\\s，。！？；：、“”‘’（）【】《》]", "");
    }

    private CustomerAiConfig effectiveAiConfig() {
        return aiHelper.effectiveAiConfig(StringUtils.hasText(securityShield.resolveSecret()), true);
    }

    private Long currentUserId() {
        Long id = SecurityUtils.getUserId();
        return id != null && id > 0 ? id : null;
    }

    private String currentUserName() {
        String name = SecurityUtils.getUsername();
        return StringUtils.hasText(name) ? name : "用户";
    }

    private long newId() {
        return IdWorker.getId();
    }

    private long safePage(long page) {
        return page < 1 ? 1 : Math.min(page, 100000);
    }

    private long safeSize(long size) {
        return size < 1 ? 10 : Math.min(size, 100);
    }

    @Override
    @Transactional
    public int cleanExpiredActiveSessions(int expireDays) {
        return cleanExpiredActiveSessionsInternal(null, expireDays);
    }

    @Override
    @Transactional
    public int cleanExpiredActiveSessionsForUser(Long userId, int expireDays) {
        return userId == null ? 0 : cleanExpiredActiveSessionsInternal(userId, expireDays);
    }

    private int cleanExpiredActiveSessionsInternal(Long userId, int expireDays) {
        int defaultDays = sessionProperties != null && sessionProperties.getExpireDays() > 0
                ? sessionProperties.getExpireDays() : 2;
        int days = expireDays > 0 ? expireDays : defaultDays;
        LocalDateTime cutoff = LocalDateTime.now().minusDays(days);
        List<Long> expiredIds = sessionMapper.selectExpiredActiveSessionIds(cutoff, userId);
        if (expiredIds == null || expiredIds.isEmpty()) {
            if (userId == null) {
                log.debug("【客服活跃会话治理】无超过 {} 天无对话的活跃会话需要清理", days);
            }
            return 0;
        }
        int totalDeleted = 0;
        int batchSize = 200;
        for (int i = 0; i < expiredIds.size(); i += batchSize) {
            List<Long> subList = expiredIds.subList(i, Math.min(i + batchSize, expiredIds.size()));
            deleteSessionCascade(subList);
            totalDeleted += subList.size();
        }
        if (userId == null) {
            log.info("【客服活跃会话治理】成功自动清理 {} 个超过 {} 天无对话的活跃会话: {}", totalDeleted, days, expiredIds);
        } else {
            log.info("【客服活跃会话治理】已自动清理学员 (userId: {}) 的 {} 个超过 {} 天无对话的活跃会话: {}",
                    userId, totalDeleted, days, expiredIds);
        }
        return totalDeleted;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSessionCascade(List<Long> sessionIds) {
        if (sessionIds == null || sessionIds.isEmpty()) {
            return;
        }
        messageMapper.delete(new LambdaQueryWrapper<CustomerMessage>().in(CustomerMessage::getSessionId, sessionIds));
        evaluationMapper.delete(new LambdaQueryWrapper<CustomerEvaluation>().in(CustomerEvaluation::getSessionId, sessionIds));
        aiCallLogMapper.delete(new LambdaQueryWrapper<CustomerAiCallLog>().in(CustomerAiCallLog::getSessionId, sessionIds));
        sessionMapper.deleteBatchIds(sessionIds);
    }

    private record LocalAnswer(int score, String answer, Long id, boolean faq) {}
}
