package com.zhiwen.gateway.filter;

import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.gateway.config.properties.CaptchaProperties;
import com.zhiwen.gateway.service.ValidateCodeService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 验证码过滤器（采用非阻塞 DataBufferUtils.join + 缓存重建请求体，防止抽干下游 JSON Body）
 *
 * @author zhiwen
 */
@Component
public class ValidateCodeFilter extends AbstractGatewayFilterFactory<Object>
{
    private final static String[] VALIDATE_URL = new String[] { "/auth/login", "/auth/register" };

    @Autowired
    private ValidateCodeService validateCodeService;

    @Autowired
    private CaptchaProperties captchaProperties;

    private static final String CODE = "code";

    private static final String UUID = "uuid";

    @Override
    public GatewayFilter apply(Object config)
    {
        return (exchange, chain) -> {
            ServerHttpRequest request = exchange.getRequest();

            // 非登录/注册请求或验证码关闭，不处理
            if (!StringUtils.equalsAnyIgnoreCase(request.getURI().getPath(), VALIDATE_URL) || !captchaProperties.getEnabled())
            {
                return chain.filter(exchange);
            }

            return DataBufferUtils.join(request.getBody())
                    .defaultIfEmpty(exchange.getResponse().bufferFactory().wrap(new byte[0]))
                    .flatMap(dataBuffer -> {
                        byte[] bytes = new byte[dataBuffer.readableByteCount()];
                        dataBuffer.read(bytes);
                        DataBufferUtils.release(dataBuffer);
                        String rspStr = new String(bytes, StandardCharsets.UTF_8);
                        try
                        {
                            JSONObject obj = JSON.parseObject(rspStr);
                            if (obj == null)
                            {
                                return ServletUtils.webFluxResponseWriter(exchange.getResponse(), "验证码参数不能为空");
                            }
                            validateCodeService.checkCaptcha(obj.getString(CODE), obj.getString(UUID));
                        }
                        catch (Exception e)
                        {
                            return ServletUtils.webFluxResponseWriter(exchange.getResponse(), e.getMessage());
                        }
                        ServerHttpRequest cachedRequest = new ServerHttpRequestDecorator(request)
                        {
                            @Override
                            public Flux<DataBuffer> getBody()
                            {
                                return Flux.defer(() -> Mono.just(exchange.getResponse().bufferFactory().wrap(bytes)));
                            }
                        };
                        return chain.filter(exchange.mutate().request(cachedRequest).build());
                    });
        };
    }
}
