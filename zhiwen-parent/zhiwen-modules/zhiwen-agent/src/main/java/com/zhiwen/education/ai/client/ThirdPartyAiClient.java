package com.zhiwen.education.ai.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.education.ai.config.AiRecommendProperties;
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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 全平台统一第三方大模型适配客户端 (Pixel API / gpt-5.6-luna)。
 *
 * <p>遵循统一第三方大模型规范，全平台共用同一个第三方 API 端点与密钥。
 * 密钥自动与客服微服务 (Redis key: customer:ai:secret) 共享对齐，实现全站单一真相源。
 * 具备排队平滑等待、多智能体语义结果缓存与 20 秒快速熔断自愈能力。</p>
 */
@Component
@Primary
public class ThirdPartyAiClient {

    private static final Logger log = LoggerFactory.getLogger(ThirdPartyAiClient.class);
    private static final String REDIS_SECRET_KEY = "customer:ai:secret";

    private final AiRecommendProperties properties;
    private final ChatClient chatClient;
    private final ChatModel chatModel;
    private final RedisService redisService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestTemplate restTemplate;

    private static final long CIRCUIT_BREAKER_DURATION_MS = 20_000L; // 20秒快速自愈
    private static final int MAX_CONCURRENT_LLM_CALLS = 3;
    private static final int MAX_PROMPT_CACHE_SIZE = 500;
    private static final long PROMPT_CACHE_TTL_MS = 15 * 60 * 1000L;

    private final AtomicLong circuitBreakerOpenUntil = new AtomicLong(0L);
    private final Semaphore concurrencyPermits = new Semaphore(MAX_CONCURRENT_LLM_CALLS, true);

    private final AtomicLong springAiCallCount = new AtomicLong(0L);
    private final AtomicLong restFallbackCallCount = new AtomicLong(0L);
    private final AtomicLong cacheHitCount = new AtomicLong(0L);
    private final AtomicLong circuitTripCount = new AtomicLong(0L);

    private record CacheItem(String content, long expireAt) {}
    private final Map<String, CacheItem> promptCache = Collections.synchronizedMap(
        new LinkedHashMap<>(128, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CacheItem> eldest) {
                return size() > MAX_PROMPT_CACHE_SIZE;
            }
        }
    );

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

    /**
     * 解析全站统一的第三方 API Key (优先配置属性，次选 Redis customer:ai:secret 共享密钥)
     */
    public String resolveEffectiveApiKey() {
        String key = properties.getApiKey();
        if (StringUtils.hasText(key) && !"sk-zhiwen-spring-ai-token".equals(key.trim())) {
            return key.trim();
        }
        if (redisService != null) {
            try {
                String cached = redisService.getCacheObject(REDIS_SECRET_KEY);
                if (StringUtils.hasText(cached)) {
                    return cached.trim().replaceFirst("^Bearer\\s+", "").trim();
                }
            } catch (Exception ex) {
                log.warn("[ThirdPartyAiClient] 从 Redis 读取共享第三方 API 密钥失败: {}", ex.getMessage());
            }
        }
        return null;
    }

    /**
     * 校验第三方大模型是否处于可用状态
     */
    public boolean isAvailable() {
        if (System.currentTimeMillis() < circuitBreakerOpenUntil.get()) {
            return false;
        }
        return properties.isEnabled() && StringUtils.hasText(resolveEffectiveApiKey());
    }

    /**
     * 统一调用第三方 Pixel 大模型 (gpt-5.6-luna)，集成多智能体语义缓存与并发排队
     *
     * @param systemPrompt 系统角色提示词
     * @param userPrompt   用户提示词与上下文
     * @return 第三方大模型生成文本；若失败或熔断则返回 null 触发本地内生规则
     */
    public String generate(String systemPrompt, String userPrompt) {
        if (!isAvailable()) {
            return null;
        }

        String apiKey = resolveEffectiveApiKey();
        if (!StringUtils.hasText(apiKey)) {
            return null;
        }

        // 1. 有界 LRU 语义提示缓存速查 (TTL 15 分钟，上限 500 条无清空雪崩)
        String cacheKey = (systemPrompt != null ? systemPrompt : "") + "|||" + (userPrompt != null ? userPrompt : "");
        CacheItem cached = promptCache.get(cacheKey);
        if (cached != null && System.currentTimeMillis() < cached.expireAt()) {
            cacheHitCount.incrementAndGet();
            log.info("[ThirdPartyAI] 命中多智能体提示缓存，耗时 0ms 直接交付");
            return cached.content();
        }

        // 2. 并发信号量平滑排队：允许最多 3 路并发并在 2500ms 窗口内平滑等待
        boolean acquired = false;
        try {
            acquired = concurrencyPermits.tryAcquire(2500, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }

        if (!acquired) {
            log.info("[ThirdPartyAI] 超过并发许可等待阈值(2500ms)，平滑降级至本地确定性知识图谱规则");
            return null;
        }

        try {
            String baseUrl = properties.getBaseUrl();
            if (!StringUtils.hasText(baseUrl)) {
                baseUrl = "https://ai-pixel.online";
            }
            baseUrl = baseUrl.trim().replaceAll("/v1/?$", "");
            try {
                java.net.URI uri = java.net.URI.create(baseUrl);
                String host = uri.getHost();
                if (isPrivateOrInternalHost(host)) {
                    log.warn("[ThirdPartyAI SSRF Defense] 拦截非法内网或元数据请求: {}", host);
                    return null;
                }
            } catch (Exception ex) {
                log.warn("[ThirdPartyAI SSRF Defense] 无效的 baseUrl: {}", baseUrl);
                return null;
            }

            double temp = properties.getTemperature() > 0 ? properties.getTemperature() : 0.6;
            List<String> modelCandidates = new ArrayList<>();
            if (StringUtils.hasText(properties.getModel())) {
                modelCandidates.add(properties.getModel().trim());
            }
            for (String fallbackModel : List.of("gpt-5.6-luna", "deepseek-v3", "qwen-turbo")) {
                if (!modelCandidates.contains(fallbackModel)) {
                    modelCandidates.add(fallbackModel);
                }
            }

            // 3. 优先通过官方 Spring AI ChatClient 执行主模型推理（真正激活 Spring AI 模型抽象）
            if (chatClient != null) {
                String primaryModel = modelCandidates.get(0);
                try {
                    OpenAiChatOptions chatOptions = OpenAiChatOptions.builder()
                        .model(primaryModel)
                        .temperature(temp)
                        .maxTokens(350)
                        .build();
                    ChatClient.ChatClientRequestSpec spec = chatClient.prompt();
                    if (StringUtils.hasText(systemPrompt)) {
                        spec = spec.system(systemPrompt.trim());
                    }
                    String aiText = spec
                        .user(userPrompt != null ? userPrompt.trim() : "")
                        .options(chatOptions)
                        .call()
                        .content();
                    if (StringUtils.hasText(aiText)) {
                        String clean = aiText.trim();
                        springAiCallCount.incrementAndGet();
                        promptCache.put(cacheKey, new CacheItem(clean, System.currentTimeMillis() + PROMPT_CACHE_TTL_MS));
                        log.info("[Spring AI ChatClient] 推理成功 ({} / {}), 字符数: {}", baseUrl, primaryModel, clean.length());
                        return clean;
                    }
                } catch (Exception springAiEx) {
                    log.warn("[Spring AI ChatClient] 主通道 [{}] 调用异常，切换多通道兼容轮询: {}", primaryModel, springAiEx.getMessage());
                }
            }

            // 4. 多通道兼容轮询兜底 (支持 Redis 动态刷新 Key 后的热恢复)
            String url = baseUrl + "/v1/chat/completions";
            List<Map<String, String>> messages = new ArrayList<>();
            if (StringUtils.hasText(systemPrompt)) {
                Map<String, String> sysMsg = new LinkedHashMap<>();
                sysMsg.put("role", "system");
                sysMsg.put("content", systemPrompt.trim());
                messages.add(sysMsg);
            }
            Map<String, String> userMsg = new LinkedHashMap<>();
            userMsg.put("role", "user");
            userMsg.put("content", userPrompt != null ? userPrompt.trim() : "");
            messages.add(userMsg);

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

                    HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
                    ResponseEntity<String> response = restTemplate.postForEntity(url, entity, String.class);
                    if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                        JsonNode root = objectMapper.readTree(response.getBody());
                        String content = extractContent(root);
                        if (StringUtils.hasText(content)) {
                            String clean = content.trim();
                            restFallbackCallCount.incrementAndGet();
                            log.info("[ThirdPartyAI] 兼容轮询成功 ({} / {}), 字符数: {}", baseUrl, model, clean.length());
                            promptCache.put(cacheKey, new CacheItem(clean, System.currentTimeMillis() + PROMPT_CACHE_TTL_MS));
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

            // 修复原吞异常 Bug：当全部候选通道均失败时，立即触发 20 秒快速原子熔断
            if (failedChannels >= modelCandidates.size()) {
                tripCircuitBreaker(lastException);
            }
        } catch (Exception ex) {
            tripCircuitBreaker(ex);
        } finally {
            if (acquired) {
                concurrencyPermits.release();
            }
        }

        return null;
    }

    private void tripCircuitBreaker(Exception ex) {
        long resumeTime = System.currentTimeMillis() + CIRCUIT_BREAKER_DURATION_MS;
        circuitBreakerOpenUntil.set(resumeTime);
        circuitTripCount.incrementAndGet();
        String model = properties.getModel() != null ? properties.getModel() : "gpt-5.6-luna";
        String errMsg = ex != null ? ex.getMessage() : "all model channels failed";
        if (errMsg != null && (errMsg.contains("429") || errMsg.contains("Concurrency"))) {
            log.warn("[ThirdPartyAI] 第三方大模型 ({}) 触发限流 (HTTP 429)，已开启 20 秒原子熔断降级至本地知识图谱规则", model);
        } else {
            log.warn("[ThirdPartyAI] 全通道调用失败 ({})，已开启 20 秒快速原子熔断保护: {}", model, errMsg);
        }
    }

    /**
     * 真正逐字 Token 流式推理：优先通过 Spring AI ChatClient.stream().content() 实时推送增量词元；
     * 若上游模型未就绪或触发熔断，则自动将兜底文本按语义分片平滑流式输出，确保前端打字机体验连续无阻。
     */
    public String streamGenerate(String systemPrompt, String userPrompt, String fallbackText, java.util.function.Consumer<String> onDelta) {
        StringBuilder full = new StringBuilder();
        if (isAvailable() && chatClient != null) {
            boolean acquired = false;
            try {
                acquired = concurrencyPermits.tryAcquire(1800, TimeUnit.MILLISECONDS);
                if (acquired) {
                    String model = StringUtils.hasText(properties.getModel()) ? properties.getModel().trim() : "gpt-5.6-luna";
                    double temp = properties.getTemperature() > 0 ? properties.getTemperature() : 0.6;
                    OpenAiChatOptions opts = OpenAiChatOptions.builder()
                            .model(model)
                            .temperature(temp)
                            .maxTokens(280)
                            .build();
                    ChatClient.ChatClientRequestSpec spec = chatClient.prompt();
                    if (StringUtils.hasText(systemPrompt)) {
                        spec = spec.system(systemPrompt.trim());
                    }
                    Iterable<String> chunks = spec
                            .user(userPrompt != null ? userPrompt.trim() : "")
                            .options(opts)
                            .stream()
                            .content()
                            .toIterable();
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
                    concurrencyPermits.release();
                }
            }
        }
        String fb = StringUtils.hasText(fallbackText) ? fallbackText : "";
        if (!fb.isEmpty() && onDelta != null) {
            int step = 8;
            for (int i = 0; i < fb.length(); i += step) {
                String chunk = fb.substring(i, Math.min(fb.length(), i + step));
                onDelta.accept(chunk);
            }
        }
        return fb;
    }

    /**
     * 获取 Spring AI 客户端运行遥测快照（用于监控与答辩展示）
     */
    public Map<String, Object> getTelemetrySnapshot() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("springAiChatClientReady", chatClient != null);
        stats.put("springAiCalls", springAiCallCount.get());
        stats.put("restFallbackCalls", restFallbackCallCount.get());
        stats.put("cacheHits", cacheHitCount.get());
        stats.put("cacheSize", promptCache.size());
        stats.put("circuitTrips", circuitTripCount.get());
        stats.put("circuitOpen", System.currentTimeMillis() < circuitBreakerOpenUntil.get());
        stats.put("maxConcurrency", MAX_CONCURRENT_LLM_CALLS);
        return stats;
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
            JsonNode first = choices.get(0);
            JsonNode message = first.path("message");
            if (message.has("content")) {
                return message.path("content").asText();
            }
        }
        return null;
    }

    private static boolean isPrivateOrInternalHost(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }
        String lower = host.trim().toLowerCase();
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")) {
            return true;
        }
        if ("100.100.200.200".equals(lower) || "169.254.169.254".equals(lower)) {
            return true;
        }
        try {
            java.net.InetAddress addr = java.net.InetAddress.getByName(lower);
            if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()) {
                return true;
            }
            byte[] bytes = addr.getAddress();
            if (bytes.length == 4) {
                int b0 = bytes[0] & 0xFF;
                int b1 = bytes[1] & 0xFF;
                if (b0 == 10 || (b0 == 172 && (b1 >= 16 && b1 <= 31)) || (b0 == 192 && b1 == 168) || (b0 == 127) || (b0 == 169 && b1 == 254) || (b0 == 100 && (b1 >= 64 && b1 <= 127))) {
                    return true;
                }
            }
        } catch (Exception ex) {
            return true;
        }
        return false;
    }
}