package com.zhiwen.customer.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 第三方 AI 配置。
 *
 * <p>这里明确使用可配置的第三方 Pixel API，不引入或默认指向官方 OpenAI API。</p>
 */
@Data
@ConfigurationProperties(prefix = "customer.ai")
public class CustomerAiProperties {

    private String baseUrl = "https://api.ai-pixel.online";

    private String endpointPath = "/v1/chat/completions";

    private String model = "gpt-6.2-sol";

    /** 服务端环境变量中的 Key；不返回给前端。 */
    private String secret;

    private int timeoutMs = 30000;

    private int maxRetries = 1;

    /** 允许访问的 AI Host 白名单（默认剔除 localhost / 127.0.0.1 等回环地址，防止 SSRF；本地调试可通过环境变量显式注入） */
    private String allowedHosts = "ai-pixel.online,api.ai-pixel.online,api.openai.com,api.deepseek.com,dashscope.aliyuncs.com,api.moonshot.cn";

    private int rateLimitPerMinute = 10;

    private long rateWindowSeconds = 60L;

    private String systemPrompt = "你是智问学伴的在线客服，请使用简洁、友好、准确的中文回答学习平台用户的问题；不确定时请明确说明，不要编造订单或账号信息。";
}
