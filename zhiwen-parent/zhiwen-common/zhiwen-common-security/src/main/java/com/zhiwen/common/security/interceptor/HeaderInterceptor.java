package com.zhiwen.common.security.interceptor;

import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.context.SecurityContextHolder;
import com.zhiwen.common.core.utils.ServletUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.security.auth.AuthUtil;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.system.api.model.LoginUser;

/**
 * 自定义请求头拦截器，将Header数据封装到线程变量中方便获取并绑定全链路 traceId。
 * 注意：禁止 inheritable=true 绑定 HttpServletRequest，防止异步线程持有已被 Tomcat 复用的请求对象。
 *
 * @author zhiwen
 */
public class HeaderInterceptor implements AsyncHandlerInterceptor
{
    public static final String TRACE_ID_HEADER = "X-Request-Id";
    public static final String MDC_TRACE_ID = "traceId";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception
    {
        String traceId = ServletUtils.getHeader(request, TRACE_ID_HEADER);
        if (StringUtils.isEmpty(traceId) || !traceId.matches("^[A-Za-z0-9._-]{1,64}$"))
        {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        MDC.put(MDC_TRACE_ID, traceId);
        if (response != null)
        {
            response.setHeader(TRACE_ID_HEADER, traceId);
        }

        if (!(handler instanceof HandlerMethod))
        {
            return true;
        }

        String fromSource = ServletUtils.getHeader(request, SecurityConstants.FROM_SOURCE);
        boolean isInner = SecurityConstants.INNER.equals(fromSource);

        String token = SecurityUtils.getToken(request);
        if (StringUtils.isNotEmpty(token))
        {
            LoginUser loginUser = AuthUtil.getLoginUser(token);
            if (StringUtils.isNotNull(loginUser))
            {
                AuthUtil.verifyLoginUserExpire(loginUser);
                SecurityContextHolder.set(SecurityConstants.LOGIN_USER, loginUser);
                SecurityContextHolder.setUserId(loginUser.getUserid() != null ? loginUser.getUserid().toString() : null);
                SecurityContextHolder.setUserName(loginUser.getUsername());
                SecurityContextHolder.setUserKey(loginUser.getToken());
                SecurityContextHolder.set(SecurityConstants.AUTHORIZATION_HEADER, ServletUtils.getHeader(request, SecurityConstants.AUTHORIZATION_HEADER));
            }
        }
        else if (isInner)
        {
            // 仅对受信任的内部微服务 Feign 调用读取 Header 传递的用户身份
            SecurityContextHolder.setUserId(ServletUtils.getHeader(request, SecurityConstants.DETAILS_USER_ID));
            SecurityContextHolder.setUserName(ServletUtils.getHeader(request, SecurityConstants.DETAILS_USERNAME));
            SecurityContextHolder.setUserKey(ServletUtils.getHeader(request, SecurityConstants.USER_KEY));
            SecurityContextHolder.set(SecurityConstants.AUTHORIZATION_HEADER, ServletUtils.getHeader(request, SecurityConstants.AUTHORIZATION_HEADER));
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex)
            throws Exception
    {
        SecurityContextHolder.remove();
        MDC.remove(MDC_TRACE_ID);
    }
}
