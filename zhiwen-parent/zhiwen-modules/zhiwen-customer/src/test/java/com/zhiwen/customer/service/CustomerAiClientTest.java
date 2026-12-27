package com.zhiwen.customer.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.customer.config.CustomerAiProperties;
import com.zhiwen.customer.domain.CustomerAiConfig;
import com.zhiwen.customer.domain.CustomerMessage;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 第三方 Pixel AI 客户端契约测试。
 *
 * <p>测试使用本地 HTTP mock，不访问官方 OpenAI，也不会消耗真实第三方 Key。</p>
 */
class CustomerAiClientTest {

    private RestTemplate restTemplate;
    private MockRestServiceServer server;
    private RedisService redisService;
    private CustomerAiProperties properties;
    private CustomerAiClient client;

    @BeforeEach
    void setUp() {
        restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        redisService = mock(RedisService.class);
        when(redisService.getCacheObject("customer:ai:secret")).thenReturn("pixel-test-key");
        properties = new CustomerAiProperties();
        properties.setSecret("");
        client = new CustomerAiClient(restTemplate, new ObjectMapper(), redisService, properties);
    }

    @Test
    void shouldParsePixelResponsesPayloadAndKeepConversationHistory() {
        CustomerAiConfig config = config("/v1/responses");
        CustomerMessage historyMessage = new CustomerMessage();
        historyMessage.setMessageType(1);
        historyMessage.setContent("之前的问题");

        server.expect(requestTo("https://api.ai-pixel.online/v1/responses"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer pixel-test-key"))
                .andExpect(jsonPath("$.model").value("gpt-5.6-luna"))
                .andExpect(jsonPath("$.instructions").isNotEmpty())
                .andExpect(jsonPath("$.input[0].role").value("user"))
                .andExpect(jsonPath("$.input[1].role").value("user"))
                .andExpect(jsonPath("$.input[1].content").value("现在的问题"))
                .andRespond(withSuccess(
                        "{\"id\":\"resp_1\",\"output_text\":\"已收到，我来帮你处理。\","
                                + "\"usage\":{\"input_tokens\":7,\"output_tokens\":5}}",
                        MediaType.APPLICATION_JSON));

        AiReply reply = client.ask(config, List.of(historyMessage), "现在的问题");

        assertThat(reply).isNotNull();
        assertThat(reply.getContent()).isEqualTo("已收到，我来帮你处理。");
        assertThat(reply.getTokenUsage()).isEqualTo(12);
        assertThat(reply.getModel()).isEqualTo("gpt-5.6-luna");
        server.verify();
    }

    @Test
    void shouldParseChatCompletionsCompatiblePayload() {
        CustomerAiConfig config = config("/v1/chat/completions");

        server.expect(requestTo("https://api.ai-pixel.online/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value(properties.getSystemPrompt()))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("你好"))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\","
                                + "\"content\":\"你好，我是智问学伴。\"}}],"
                                + "\"usage\":{\"total_tokens\":9}}",
                        MediaType.APPLICATION_JSON));

        AiReply reply = client.ask(config, List.of(), "你好");

        assertThat(reply).isNotNull();
        assertThat(reply.getContent()).isEqualTo("你好，我是智问学伴。");
        assertThat(reply.getTokenUsage()).isEqualTo(9);
        server.verify();
    }

    @Test
    void shouldRejectNonPixelHostWithoutSendingRequest() {
        CustomerAiConfig config = config("/v1/responses");
        config.setBaseUrl("https://not-allowed.example");

        AiReply reply = client.ask(config, List.of(), "不会发送");

        assertThat(reply).isNull();
        server.verify();
    }

    @Test
    void shouldDegradeWhenThirdPartyKeyIsMissing() {
        when(redisService.getCacheObject("customer:ai:secret")).thenReturn("");
        CustomerAiConfig config = config("/v1/responses");

        AiReply reply = client.ask(config, List.of(), "没有 Key");

        assertThat(reply).isNull();
        server.verify();
    }

    @Test
    void shouldPreferTransientRequestKeyWithoutReadingOrPersistingIt() {
        when(redisService.getCacheObject("customer:ai:secret")).thenReturn("");
        CustomerAiConfig config = config("/v1/responses");

        server.expect(requestTo("https://api.ai-pixel.online/v1/responses"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer request-only-key"))
                .andExpect(jsonPath("$.model").value("gpt-5.6-luna"))
                .andRespond(withSuccess(
                        "{\"output_text\":\"本次请求使用临时 Key。\"}",
                        MediaType.APPLICATION_JSON));

        AiReply reply = client.ask(config, List.of(), "临时 Key 测试", " Bearer request-only-key ");

        assertThat(reply).isNotNull();
        assertThat(reply.getContent()).isEqualTo("本次请求使用临时 Key。");
        server.verify();
    }

    @Test
    void shouldCacheAskRawAndTripCircuitBreakerOnFailure() {
        CustomerAiConfig config = config("/v1/chat/completions");

        // 1. 首次 askRaw 请求命中远端，第二次相同提示词直接命中本地有界 LRU 缓存（不会发出第二次 HTTP 请求）
        server.expect(requestTo("https://api.ai-pixel.online/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"缓存复用结果\"}}]}",
                        MediaType.APPLICATION_JSON));

        String r1 = client.askRaw(config, "你是分类器", "申请退款");
        String r2 = client.askRaw(config, "你是分类器", "申请退款");
        assertThat(r1).isEqualTo("缓存复用结果");
        assertThat(r2).isEqualTo("缓存复用结果");
        server.verify();

        // 2. 触发上游 429 限流后立即开启 20 秒原子熔断，后续请求零网络开销直接降级
        server.reset();
        server.expect(requestTo("https://api.ai-pixel.online/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withTooManyRequests());

        AiReply failed = client.ask(config, List.of(), "触发限流");
        assertThat(failed).isNull();
        AiReply fastFail = client.ask(config, List.of(), "熔断窗口内快速降级");
        assertThat(fastFail).isNull();
        server.verify();
    }

    private CustomerAiConfig config(String endpointPath) {
        CustomerAiConfig config = new CustomerAiConfig();
        config.setProvider("pixel");
        config.setBaseUrl("https://api.ai-pixel.online");
        config.setEndpointPath(endpointPath);
        config.setModel("gpt-5.6-luna");
        config.setEnabled(1);
        config.setMaxRetries(0);
        config.setSystemPrompt(properties.getSystemPrompt());
        return config;
    }
}
