package com.zhiwen.common.security.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
 * 自定义请求头拦截器，将Header数据封装到线程变量中方便获取
 * 注意：此拦截器会同时验证当前用户有效期自动刷新有效期
 *
 * @author zhiwen
 */
public class HeaderInterceptor implements AsyncHandlerInterceptor
{
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception
    {
        if (!(handler instanceof HandlerMethod))
        {
            return true;
        }

        String fromSource = ServletUtils.getHeader(request, SecurityConstants.FROM_SOURCE);
        boolean isInner = SecurityConstants.INNER.equals(fromSource);

        try
        {
            org.springframework.web.context.request.RequestContextHolder.setRequestAttributes(
                    new org.springframework.web.context.request.ServletRequestAttributes(request), true);
        }
        catch (Exception ignored)
        {
        }

        String token = SecurityUtils.getToken();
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
    }
}
