package com.zhiwen.common.security.feign;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.context.SecurityContextHolder;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.utils.ip.IpUtils;
import com.zhiwen.common.security.interceptor.HeaderInterceptor;
import feign.RequestInterceptor;
import feign.RequestTemplate;

/**
 * feign 请求拦截器（透传身份头与全链路 X-Request-Id traceId）
 *
 * @author zhiwen
 */
@Component
public class FeignRequestInterceptor implements RequestInterceptor
{
    @Override
    public void apply(RequestTemplate requestTemplate)
    {
        String traceId = MDC.get(HeaderInterceptor.MDC_TRACE_ID);
        if (StringUtils.isNotEmpty(traceId))
        {
            requestTemplate.header(HeaderInterceptor.TRACE_ID_HEADER, traceId);
        }

        HttpServletRequest httpServletRequest = ServletUtils.getRequest();
        Map<String, String> headers = null;
        if (StringUtils.isNotNull(httpServletRequest))
        {
            try
            {
                // 探测请求对象是否仍有效绑定（Tomcat回收后调用会抛 IllegalStateException）
                httpServletRequest.getMethod();
                headers = ServletUtils.getHeaders(httpServletRequest);
            }
            catch (Exception e)
            {
                headers = null;
            }
        }

        if (headers != null && !headers.isEmpty())
        {
            String reqTraceId = headers.get(HeaderInterceptor.TRACE_ID_HEADER);
            if (StringUtils.isEmpty(traceId) && StringUtils.isNotEmpty(reqTraceId))
            {
                requestTemplate.header(HeaderInterceptor.TRACE_ID_HEADER, reqTraceId);
            }
            // 传递用户信息请求头，防止丢失
            String userId = headers.get(SecurityConstants.DETAILS_USER_ID);
            if (StringUtils.isNotEmpty(userId))
            {
                requestTemplate.header(SecurityConstants.DETAILS_USER_ID, userId);
            }
            String userKey = headers.get(SecurityConstants.USER_KEY);
            if (StringUtils.isNotEmpty(userKey))
            {
                requestTemplate.header(SecurityConstants.USER_KEY, userKey);
            }
            String userName = headers.get(SecurityConstants.DETAILS_USERNAME);
            if (StringUtils.isNotEmpty(userName))
            {
                requestTemplate.header(SecurityConstants.DETAILS_USERNAME, userName);
            }
            String authentication = headers.get(SecurityConstants.AUTHORIZATION_HEADER);
            if (StringUtils.isNotEmpty(authentication))
            {
                requestTemplate.header(SecurityConstants.AUTHORIZATION_HEADER, authentication);
            }

            // 配置客户端IP
            requestTemplate.header("X-Forwarded-For", IpUtils.getIpAddr());
        }
        else
        {
            // B48: 异步线程/线程池调用 Feign 时，HttpServletRequest 为空或已被回收，从 TransmittableThreadLocal (SecurityContextHolder) 兜底读取
            String userId = SecurityContextHolder.getUserId() != null && SecurityContextHolder.getUserId() > 0
                    ? String.valueOf(SecurityContextHolder.getUserId()) : SecurityContextHolder.get(SecurityConstants.DETAILS_USER_ID);
            if (StringUtils.isNotEmpty(userId))
            {
                requestTemplate.header(SecurityConstants.DETAILS_USER_ID, userId);
            }
            String userKey = SecurityContextHolder.getUserKey();
            if (StringUtils.isNotEmpty(userKey))
            {
                requestTemplate.header(SecurityConstants.USER_KEY, userKey);
            }
            String userName = SecurityContextHolder.getUserName();
            if (StringUtils.isNotEmpty(userName))
            {
                requestTemplate.header(SecurityConstants.DETAILS_USERNAME, userName);
            }
            String authentication = SecurityContextHolder.get(SecurityConstants.AUTHORIZATION_HEADER);
            if (StringUtils.isNotEmpty(authentication))
            {
                requestTemplate.header(SecurityConstants.AUTHORIZATION_HEADER, authentication);
            }
        }
    }
}
