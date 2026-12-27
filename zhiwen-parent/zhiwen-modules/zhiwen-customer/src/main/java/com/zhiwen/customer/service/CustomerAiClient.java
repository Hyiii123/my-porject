package com.zhiwen.customer.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.utils.AiResilienceExecutor;
import com.zhiwen.common.core.utils.SsrfGuard;
import com.zhiwen.common.core.utils.crypto.AesCryptoUtil;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.domain.CustomerMessage;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * Pixel 第三方 AI 客户端。
 * 弹性治理（熔断器、公平并发信号量、有界 TTL LRU 缓存）与 SSRF 防护统一委托至 common-core。
 */
@Service
public class CustomerAiClient {

    private static final Logger log = LoggerFactory.getLogger(CustomerAiClient.class);
    private static final String SECRET_KEY = "customer:ai:secret";

    private final AiResilienceExecutor resilience = new AiResilienceExecutor(
            3, 20_000L, 500, 10 * 60 * 1000L);
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final RedisService redisService;
    private final CustomerAiProperties properties;

    public CustomerAiClient(RestTemplate restTemplate, ObjectMapper objectMapper,
                            RedisService redisService, CustomerAiProperties properties) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.redisService = redisService;
        this.properties = properties;
    }

    public AiReply ask(CustomerAiConfig config, List<CustomerMessage> history, String userMessage) {
        return ask(config, history, userMessage, null);
    }

    public AiReply ask(CustomerAiConfig config, List<CustomerMessage> history, String userMessage,
                       String requestApiKey) {
        return askWithImage(config, history, userMessage, null, requestApiKey);
    }

    /**
     * 支持多模态图片识图问答：当 imageDataUrl 非空时按 OpenAI Vision / Responses 多模态协议发送；
     * 若上游模型暂不支持图片，自动降级为纯文本提问。
     */
    public AiReply askWithImage(CustomerAiConfig config, List<CustomerMessage> history, String userMessage,
                                String imageDataUrl, String requestApiKey) {
        if (config == null || !Integer.valueOf(1).equals(config.getEnabled())) {
            return null;
        }
        int retryCount = Math.min(Math.max(config.getMaxRetries() == null ? 0 : config.getMaxRetries(), 0), 1);
        AiReply reply = executeResilientPost(config, requestApiKey,
                buildRequest(config, history, userMessage, imageDataUrl), retryCount, false);
        if (reply == null && StringUtils.hasText(imageDataUrl) && !resilience.isCircuitOpen()) {
            log.info("多模态视觉请求未返回有效结果，尝试文本上下文降级调用");
            reply = executeResilientPost(config, requestApiKey,
                    buildRequest(config, history, "[用户上传了一张图片] " + (userMessage != null ? userMessage : ""), null), 0, false);
        }
        return reply;
    }

    public String askRaw(CustomerAiConfig config, String systemPrompt, String userMessage) {
        if (config == null || !Integer.valueOf(1).equals(config.getEnabled())) {
            return null;
        }
        String cacheKey = (config.getModel() != null ? config.getModel() : "") + "|||"
                + (systemPrompt != null ? systemPrompt : "") + "|||"
                + (userMessage != null ? userMessage : "");
        String cached = resilience.getCached(cacheKey);
        if (cached != null) {
            return cached;
        }

        List<Map<String, String>> messages = new ArrayList<>();
        if (StringUtils.hasText(systemPrompt)) {
            messages.add(Map.of("role", "system", "content", systemPrompt));
        }
        messages.add(Map.of("role", "user", "content", userMessage != null ? userMessage : ""));

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", config.getModel() != null ? config.getModel() : "gpt-5.6-luna");
        String endpoint = config.getEndpointPath() == null ? "" : config.getEndpointPath().toLowerCase();
        if (endpoint.contains("chat/completions")) {
            requestBody.put("messages", messages);
        } else {
            requestBody.put("input", messages);
            requestBody.put("instructions", systemPrompt);
        }

        AiReply reply = executeResilientPost(config, null, requestBody, 0, true);
        if (reply != null && StringUtils.hasText(reply.getContent())) {
            String clean = reply.getContent().trim();
            resilience.putCache(cacheKey, clean);
            return clean;
        }
        return null;
    }

    /**
     * 统一弹性 HTTP POST 执行主干：熔断预检 -> 密钥与 SSRF 校验 -> 信号量排队 -> 有限重试 -> 熔断保护
     */
    private AiReply executeResilientPost(CustomerAiConfig config, String requestApiKey,
                                         Map<String, Object> requestBody, int maxRetries, boolean honorCustomTimeout) {
        if (resilience.isCircuitOpen()) {
            log.warn("客服/面试 AI 熔断保护窗口生效中，立即降级至本地引擎");
            return null;
        }
        String secret = resolveSecret(config, requestApiKey);
        if (!StringUtils.hasText(secret)) {
            return null;
        }
        String url = buildUrl(config.getBaseUrl(), config.getEndpointPath());
        if (url == null) {
            log.warn("Pixel AI 地址校验未通过: {}", config.getBaseUrl());
            return null;
        }

        boolean acquired;
        try {
            acquired = resilience.tryAcquirePermit(2500);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return null;
        }
        if (!acquired) {
            log.warn("客服/面试 AI 超过并发等待阈值(2500ms)，平滑降级");
            return null;
        }

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setAccept(List.of(MediaType.APPLICATION_JSON));
            headers.setBearerAuth(secret);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
            RestTemplate rt = resolveRestTemplate(config, honorCustomTimeout);

            boolean shouldTripCircuit = true;
            for (int attempt = 0; attempt <= maxRetries; attempt++) {
                try {
                    ResponseEntity<String> response = rt.postForEntity(url, entity, String.class);
                    if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                        AiReply reply = parseReply(response.getBody(), config.getModel());
                        if (reply != null && StringUtils.hasText(reply.getContent())) {
                            return reply;
                        }
                        log.warn("第三方 AI 返回成功但没有可识别的文本内容");
                        shouldTripCircuit = false;
                        return null;
                    }
                    int code = response.getStatusCode().value();
                    log.warn("第三方 AI 返回非成功状态: {}", code);
                    if (code == 400 || code == 422) {
                        shouldTripCircuit = false;
                        break;
                    }
                    if (code == 429) {
                        break;
                    }
                } catch (RuntimeException ex) {
                    String errMsg = ex.getMessage();
                    log.warn("调用第三方 Pixel AI 失败，第{}次尝试: {}", attempt + 1, errMsg);
                    if (errMsg != null && (errMsg.contains("400 ") || errMsg.contains("422 ") || errMsg.contains("invalid_request_error"))) {
                        shouldTripCircuit = false;
                        break;
                    }
                    if (errMsg != null && (errMsg.contains("429") || errMsg.contains("timed out"))) {
                        break;
                    }
                }
            }
            if (shouldTripCircuit) {
                resilience.tripCircuit();
                log.warn("客服/面试 AI 触发 20 秒原子快速熔断，保护微服务线程池");
            }
            return null;
        } finally {
            resilience.releasePermit();
        }
    }

    private RestTemplate resolveRestTemplate(CustomerAiConfig config, boolean honorCustomTimeout) {
        if (honorCustomTimeout && config.getTimeoutMs() != null && config.getTimeoutMs() > 0) {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Math.min(config.getTimeoutMs(), 8000));
            factory.setReadTimeout(config.getTimeoutMs());
            return new RestTemplate(factory);
        }
        return this.restTemplate;
    }

    private Map<String, Object> buildRequest(CustomerAiConfig config, List<CustomerMessage> history,
                                             String userMessage, String imageDataUrl) {
        String endpoint = config.getEndpointPath() == null ? "" : config.getEndpointPath().toLowerCase();
        boolean isChatCompletions = endpoint.contains("chat/completions");
        List<Map<String, Object>> messages = new ArrayList<>();

        if (history != null && !history.isEmpty()) {
            int charBudget = 6000;
            int currentChars = 0;
            List<CustomerMessage> recent = history.stream().skip(Math.max(0, history.size() - 12L)).toList();
            List<Map<String, Object>> budgetMessages = new ArrayList<>();
            for (int i = recent.size() - 1; i >= 0; i--) {
                CustomerMessage m = recent.get(i);
                String text = m.getContent() == null ? "" : m.getContent()
                        .replaceAll("\\[IMG_ATTACHMENT:[^\\]]+\\]", "[用户图片]")
                        .trim();
                if (text.isEmpty()) continue;
                String role = m.getMessageType() != null && m.getMessageType() == 1 ? "user" : "assistant";
                if (currentChars + text.length() > charBudget) {
                    int remaining = charBudget - currentChars;
                    if (remaining > 100) {
                        budgetMessages.add(0, Map.of("role", role, "content", text.substring(text.length() - remaining)));
                    }
                    break;
                }
                currentChars += text.length();
                budgetMessages.add(0, Map.of("role", role, "content", text));
            }
            messages.addAll(budgetMessages);
        }

        String safeUserMessage = userMessage != null && userMessage.length() > 3000
                ? userMessage.substring(0, 3000) : (userMessage != null ? userMessage.trim() : "");
        boolean usableImageUrl = StringUtils.hasText(imageDataUrl)
                && (imageDataUrl.startsWith("data:image/") || imageDataUrl.startsWith("http://") || imageDataUrl.startsWith("https://"));
        if (usableImageUrl) {
            List<Map<String, Object>> parts = new ArrayList<>();
            parts.add(Map.of("type", isChatCompletions ? "text" : "input_text",
                    "text", StringUtils.hasText(safeUserMessage) ? safeUserMessage : "请分析这张图片的内容并给出解答。"));
            if (isChatCompletions) {
                parts.add(Map.of("type", "image_url", "image_url", Map.of("url", imageDataUrl)));
            } else {
                parts.add(Map.of("type", "input_image", "image_url", imageDataUrl));
            }
            Map<String, Object> userMsg = new LinkedHashMap<>();
            userMsg.put("role", "user");
            userMsg.put("content", parts);
            messages.add(userMsg);
        } else {
            messages.add(Map.of("role", "user", "content", safeUserMessage));
        }

        if (isChatCompletions && StringUtils.hasText(config.getSystemPrompt())) {
            messages.add(0, Map.of("role", "system", "content", config.getSystemPrompt().trim()));
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.getModel());
        if (isChatCompletions) {
            body.put("messages", messages);
        } else {
            body.put("input", messages);
            body.put("instructions", config.getSystemPrompt());
        }
        return body;
    }

    private AiReply parseReply(String body, String model) {
        try {
            JsonNode root = objectMapper.readTree(body);
            String text = firstText(root);
            if (!StringUtils.hasText(text)) {
                return null;
            }
            Integer tokenUsage = null;
            JsonNode usage = root.path("usage");
            if (usage.has("total_tokens")) {
                tokenUsage = usage.path("total_tokens").asInt();
            } else if (usage.has("input_tokens") || usage.has("output_tokens")) {
                tokenUsage = usage.path("input_tokens").asInt(0) + usage.path("output_tokens").asInt(0);
            }
            return new AiReply(text.trim(), tokenUsage, model);
        } catch (Exception ex) {
            log.warn("解析第三方 AI 响应失败", ex);
            return null;
        }
    }

    private String firstText(JsonNode root) {
        if (root == null || root.isNull()) {
            return null;
        }
        if (root.has("error") || root.has("errcode")) {
            log.warn("第三方 AI 返回错误报文: {}", root);
            return null;
        }
        if (root.has("code") && root.get("code").asInt(0) != 200 && root.get("code").asInt(0) != 0) {
            log.warn("第三方 AI 返回非正常业务状态码: {}", root);
            return null;
        }
        String direct = textValue(root, "output_text");
        if (direct != null) return direct;

        JsonNode choices = root.path("choices");
        if (choices.isArray() && !choices.isEmpty()) {
            JsonNode first = choices.get(0);
            String message = textValue(first.path("message"), "content");
            if (message != null) return message;
            String text = textValue(first, "text");
            if (text != null) return text;
        }
        JsonNode output = root.path("output");
        if (output.isArray()) {
            for (JsonNode item : output) {
                JsonNode content = item.path("content");
                if (content.isArray()) {
                    for (JsonNode contentItem : content) {
                        String text = textValue(contentItem, "text");
                        if (text != null) return text;
                    }
                }
                String text = textValue(item, "text");
                if (text != null) return text;
            }
        }
        for (String field : List.of("reply", "answer", "content", "message")) {
            String text = textValue(root, field);
            if (text != null) return text;
        }
        JsonNode data = root.path("data");
        return data.isObject() ? firstText(data) : null;
    }

    private String textValue(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isTextual() || value.isNumber() || value.isBoolean()) {
            return value.asText();
        }
        if (value.isArray()) {
            StringBuilder result = new StringBuilder();
            for (JsonNode item : value) {
                String text = item.isTextual() ? item.asText() : textValue(item, "text");
                if (text != null) result.append(text);
            }
            return result.isEmpty() ? null : result.toString();
        }
        return null;
    }

    private String resolveSecret(CustomerAiConfig config, String requestApiKey) {
        String requestSecret = AiResilienceExecutor.normalizeBearerSecret(requestApiKey);
        if (requestSecret != null) {
            return requestSecret;
        }
        try {
            String normalizedCached = AiResilienceExecutor.normalizeBearerSecret(redisService.getCacheObject(SECRET_KEY));
            if (normalizedCached != null) {
                return normalizedCached;
            }
        } catch (RuntimeException ex) {
            log.warn("读取客服 AI Key 缓存失败，将尝试从加密配置恢复", ex);
        }
        if (config != null && StringUtils.hasText(config.getApiKeyCiphertext())) {
            String decrypted = AesCryptoUtil.decrypt(config.getApiKeyCiphertext());
            if (StringUtils.hasText(decrypted)) {
                try {
                    redisService.setCacheObject(SECRET_KEY, decrypted);
                } catch (Exception ignored) {
                }
                return decrypted;
            }
        }
        return AiResilienceExecutor.normalizeBearerSecret(properties.getSecret());
    }

    private boolean isHostAllowed(String host) {
        if (!StringUtils.hasText(host)) {
            return false;
        }
        if (SsrfGuard.isPrivateOrInternalHost(host)) {
            log.warn("[SSRF Defense] 拦截非法内网或元数据请求: {}", host);
            return false;
        }
        String configured = properties.getAllowedHosts();
        if (!StringUtils.hasText(configured) || "*".equals(configured.trim())) {
            return true;
        }
        for (String allowed : configured.split(",")) {
            String trimmed = allowed.trim();
            if (trimmed.equalsIgnoreCase(host) || host.endsWith("." + trimmed)) {
                return true;
            }
        }
        return false;
    }

    private String buildUrl(String baseUrl, String endpointPath) {
        try {
            URI base = URI.create(baseUrl == null ? "" : baseUrl.trim());
            String scheme = base.getScheme();
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) {
                return null;
            }
            if (!isHostAllowed(base.getHost())) {
                log.warn("AI 目标域名 {} 不在允许的白名单列表中: {}", base.getHost(), properties.getAllowedHosts());
                return null;
            }
            String path = endpointPath == null ? "" : endpointPath.trim();
            if (!path.startsWith("/")) {
                path = "/" + path;
            }
            return base.toString().replaceAll("/+$", "") + path;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
