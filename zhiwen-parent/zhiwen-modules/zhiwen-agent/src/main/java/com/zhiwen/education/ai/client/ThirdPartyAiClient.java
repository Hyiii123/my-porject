package com.zhiwen.education.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.utils.AiResilienceExecutor;
import com.zhiwen.common.core.utils.SsrfGuard;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.education.ai.config.AiRecommendProperties;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * 全平台统一第三方大模型适配客户端 (Pixel API / gpt-5.6-luna)。
 * 弹性治理（熔断器、并发信号量、LRU 缓存）与 SSRF 防护统一委托至 common-core。
 */
@Component
@Primary
public class ThirdPartyAiClient {

    private static final Logger log = LoggerFactory.getLogger(ThirdPartyAiClient.class);
    private static final String REDIS_SECRET_KEY = "customer:ai:secret";
    private static final int MAX_CONCURRENT_LLM_CALLS = 3;

    private final AiRecommendProperties properties;
    private final ChatClient chatClient;
    private final ChatModel chatModel;
    private final RedisService redisService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate;
    private final AiResilienceExecutor resilience = new AiResilienceExecutor(
            MAX_CONCURRENT_LLM_CALLS, 20_000L, 500, 15 * 60 * 1000L);

    private final AtomicLong springAiCallCount = new AtomicLong(0L);
    private final AtomicLong restFallbackCallCount = new AtomicLong(0L);

    @Autowired
    public ThirdPartyAiClient(AiRecommendProperties properties,
                              @Autowired(required = false) ChatClient chatClient,
                              @Autowired(required = false) ChatModel chatModel,
                              @Autowired(required = false) RedisService redisService) {
        this.properties = properties;
        this.chatClient = chatClient;
        this.chatModel = chatModel;
        this.redisService = redisService;

        int timeout = properties.getTimeoutMs() > 0 ? properties.getTimeoutMs() : 25000;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(8000);
        factory.setReadTimeout(timeout);
        this.restTemplate = new RestTemplate(factory);
    }

    public String resolveEffectiveApiKey() {
        String key = properties.getApiKey();
        if (StringUtils.hasText(key) && !"sk-zhiwen-spring-ai-token".equals(key.trim())) {
            return key.trim();
        }
        if (redisService != null) {
            try {
                String cached = redisService.getCacheObject(REDIS_SECRET_KEY);
                return AiResilienceExecutor.normalizeBearerSecret(cached);
            } catch (Exception ex) {
                log.warn("[ThirdPartyAiClient] 从 Redis 读取共享第三方 API 密钥失败: {}", ex.getMessage());
            }
        }
        return null;
    }

    public boolean isAvailable() {
        if (resilience.isCircuitOpen()) {
            return false;
        }
        return properties.isEnabled() && StringUtils.hasText(resolveEffectiveApiKey());
    }

    public String generate(String systemPrompt, String userPrompt) {
        if (!isAvailable()) {
            return null;
        }
        String apiKey = resolveEffectiveApiKey();
        if (!StringUtils.hasText(apiKey)) {
            return null;
        }

        String cacheKey = (systemPrompt != null ? systemPrompt : "") + "|||" + (userPrompt != null ? userPrompt : "");
        String cached = resilience.getCached(cacheKey);
        if (cached != null) {
            log.info("[ThirdPartyAI] 命中多智能体提示缓存，耗时 0ms 直接交付");
            return cached;
        }

        boolean acquired;
        try {
            acquired = resilience.tryAcquirePermit(2500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        if (!acquired) {
            log.info("[ThirdPartyAI] 超过并发许可等待阈值(2500ms)，平滑降级至本地确定性知识图谱规则");
            return null;
        }

        try {
            String baseUrl = resolveSafeBaseUrl();
            if (baseUrl == null) {
                return null;
            }

            double temp = properties.getTemperature() > 0 ? properties.getTemperature() : 0.6;
            List<String> modelCandidates = resolveModelCandidates();

            if (chatClient != null) {
                String primaryModel = modelCandidates.get(0);
                try {
                    String aiText = buildPromptSpec(systemPrompt, userPrompt, primaryModel, temp, 350).call().content();
                    if (StringUtils.hasText(aiText)) {
                        String clean = aiText.trim();
                        springAiCallCount.incrementAndGet();
                        resilience.putCache(cacheKey, clean);
                        log.info("[Spring AI ChatClient] 推理成功 ({} / {}), 字符数: {}", baseUrl, primaryModel, clean.length());
                        return clean;
                    }
                } catch (Exception springAiEx) {
                    log.warn("[Spring AI ChatClient] 主通道 [{}] 调用异常，切换多通道兼容轮询: {}", primaryModel, springAiEx.getMessage());
                }
            }

            return invokeRestFallback(baseUrl, apiKey, systemPrompt, userPrompt, modelCandidates, temp, cacheKey);
        } catch (Exception ex) {
            tripCircuitBreaker(ex);
            return null;
        } finally {
            resilience.releasePermit();
        }
    }

    public String streamGenerate(String systemPrompt, String userPrompt, String fallbackText, Consumer<String> onDelta) {
        StringBuilder full = new StringBuilder();
        if (isAvailable() && chatClient != null) {
            boolean acquired = false;
            try {
                acquired = resilience.tryAcquirePermit(1800);
                if (acquired) {
                    String model = StringUtils.hasText(properties.getModel()) ? properties.getModel().trim() : "gpt-5.6-luna";
                    double temp = properties.getTemperature() > 0 ? properties.getTemperature() : 0.6;
                    Iterable<String> chunks = buildPromptSpec(systemPrompt, userPrompt, model, temp, 280)
                            .stream().content().toIterable();
                    for (String delta : chunks) {
                        if (delta != null && !delta.isEmpty()) {
                            full.append(delta);
                            if (onDelta != null) {
                                onDelta.accept(delta);
                            }
                        }
                    }
                    if (!full.isEmpty()) {
                        springAiCallCount.incrementAndGet();
                        return full.toString().trim();
                    }
                }
            } catch (Exception ex) {
                log.warn("[Spring AI Stream] 流式推理异常，切换平滑分片兜底: {}", ex.getMessage());
            } finally {
                if (acquired) {
                    resilience.releasePermit();
                }
            }
        }
        String fb = StringUtils.hasText(fallbackText) ? fallbackText : "";
        if (!fb.isEmpty() && onDelta != null) {
            for (int i = 0; i < fb.length(); i += 8) {
                onDelta.accept(fb.substring(i, Math.min(fb.length(), i + 8)));
            }
        }
        return fb;
    }

    public Map<String, Object> getTelemetrySnapshot() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("springAiChatClientReady", chatClient != null);
        stats.put("springAiCalls", springAiCallCount.get());
        stats.put("restFallbackCalls", restFallbackCallCount.get());
        stats.put("cacheHits", resilience.getCacheHitCount());
        stats.put("cacheSize", resilience.getCacheSize());
        stats.put("circuitTrips", resilience.getCircuitTripCount());
        stats.put("circuitOpen", resilience.isCircuitOpen());
        stats.put("maxConcurrency", MAX_CONCURRENT_LLM_CALLS);
        return stats;
    }

    private ChatClient.ChatClientRequestSpec buildPromptSpec(String systemPrompt, String userPrompt,
                                                             String model, double temp, int maxTokens) {
        OpenAiChatOptions opts = OpenAiChatOptions.builder()
                .model(model).temperature(temp).maxTokens(maxTokens).build();
        ChatClient.ChatClientRequestSpec spec = chatClient.prompt();
        if (StringUtils.hasText(systemPrompt)) {
            spec = spec.system(systemPrompt.trim());
        }
        return spec.user(userPrompt != null ? userPrompt.trim() : "").options(opts);
    }

    private String resolveSafeBaseUrl() {
        String baseUrl = StringUtils.hasText(properties.getBaseUrl()) ? properties.getBaseUrl() : "https://api.ai-pixel.online";
        baseUrl = baseUrl.trim().replaceAll("/v1/?$", "");
        try {
            String host = URI.create(baseUrl).getHost();
            if (SsrfGuard.isPrivateOrInternalHost(host)) {
                log.warn("[ThirdPartyAI SSRF Defense] 拦截非法内网或元数据请求: {}", host);
                return null;
            }
            return baseUrl;
        } catch (Exception ex) {
            log.warn("[ThirdPartyAI SSRF Defense] 无效的 baseUrl: {}", baseUrl);
            return null;
        }
    }

    private List<String> resolveModelCandidates() {
        List<String> candidates = new ArrayList<>();
        if (StringUtils.hasText(properties.getModel())) {
            candidates.add(properties.getModel().trim());
        }
        for (String fallbackModel : List.of("gpt-6.2-sol", "deepseek-v3", "qwen-turbo")) {
            if (!candidates.contains(fallbackModel)) {
                candidates.add(fallbackModel);
            }
        }
        return candidates;
    }

    private String invokeRestFallback(String baseUrl, String apiKey, String systemPrompt, String userPrompt,
                                      List<String> modelCandidates, double temp, String cacheKey) {
        String url = baseUrl + "/v1/chat/completions";
        List<Map<String, String>> messages = new ArrayList<>();
        if (StringUtils.hasText(systemPrompt)) {
            messages.add(Map.of("role", "system", "content", systemPrompt.trim()));
        }
        messages.add(Map.of("role", "user", "content", userPrompt != null ? userPrompt.trim() : ""));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        headers.set("Authorization", "Bearer " + apiKey);

        int failedChannels = 0;
        Exception lastException = null;
        for (String model : modelCandidates) {
            try {
                Map<String, Object> requestBody = new LinkedHashMap<>();
                requestBody.put("model", model);
                requestBody.put("messages", messages);
                requestBody.put("temperature", temp);
                requestBody.put("max_tokens", 350);

                ResponseEntity<String> response = restTemplate.postForEntity(url, new HttpEntity<>(requestBody, headers), String.class);
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    String content = extractContent(objectMapper.readTree(response.getBody()));
                    if (StringUtils.hasText(content)) {
                        String clean = content.trim();
                        restFallbackCallCount.incrementAndGet();
                        log.info("[ThirdPartyAI] 兼容轮询成功 ({} / {}), 字符数: {}", baseUrl, model, clean.length());
                        resilience.putCache(cacheKey, clean);
                        return clean;
                    }
                }
                failedChannels++;
            } catch (Exception channelEx) {
                failedChannels++;
                lastException = channelEx;
                log.warn("[ThirdPartyAI] 候选模型 [{}] 调用失败，尝试轮询下一通道: {}", model, channelEx.getMessage());
            }
        }
        if (failedChannels >= modelCandidates.size()) {
            tripCircuitBreaker(lastException);
        }
        return null;
    }

    private void tripCircuitBreaker(Exception ex) {
        resilience.tripCircuit();
        String model = properties.getModel() != null ? properties.getModel() : "gpt-5.6-luna";
        String errMsg = ex != null ? ex.getMessage() : "all model channels failed";
        if (errMsg != null && (errMsg.contains("429") || errMsg.contains("Concurrency"))) {
            log.warn("[ThirdPartyAI] 第三方大模型 ({}) 触发限流 (HTTP 429)，已开启 20 秒原子熔断降级至本地知识图谱规则", model);
        } else {
            log.warn("[ThirdPartyAI] 全通道调用失败 ({})，已开启 20 秒快速原子熔断保护: {}", model, errMsg);
        }
    }

    private String extractContent(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        if (root.has("error") || root.has("errcode")) {
            log.warn("[ThirdPartyAI] 返回错误报文: {}", root);
            return null;
        }
        JsonNode choices = root.path("choices");
        if (choices.isArray() && !choices.isEmpty()) {
            JsonNode message = choices.get(0).path("message");
            if (message.has("content")) {
                return message.path("content").asText();
            }
        }
        return null;
    }
}
