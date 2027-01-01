package com.zhiwen.common.security.handler;

import com.zhiwen.common.core.constant.HttpStatus;
import com.zhiwen.common.core.exception.DemoModeException;
import com.zhiwen.common.core.exception.InnerAuthException;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.exception.auth.NotLoginException;
import com.zhiwen.common.core.exception.auth.NotPermissionException;
import com.zhiwen.common.core.exception.auth.NotRoleException;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.web.domain.AjaxResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 全局异常处理器
 *
 * @author zhiwen
 */
@RestControllerAdvice
public class GlobalExceptionHandler
{
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * 未登录异常
     */
    @ExceptionHandler(NotLoginException.class)
    public AjaxResult handleNotLoginException(NotLoginException e, HttpServletRequest request)
    {
        String requestURI = request != null ? request.getRequestURI() : "";
        log.warn("请求地址'{}',未登录或令牌失效: {}", requestURI, e.getMessage());
        return AjaxResult.error(HttpStatus.UNAUTHORIZED, "未登录或登录状态已过期");
    }

    /**
     * 权限码异常
     */
    @ExceptionHandler(NotPermissionException.class)
    public AjaxResult handleNotPermissionException(NotPermissionException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',权限码校验失败'{}'", requestURI, e.getMessage());
        return AjaxResult.error(HttpStatus.FORBIDDEN, "没有访问权限，请联系管理员授权");
    }

    /**
     * 角色权限异常
     */
    @ExceptionHandler(NotRoleException.class)
    public AjaxResult handleNotRoleException(NotRoleException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',角色权限校验失败'{}'", requestURI, e.getMessage());
        return AjaxResult.error(HttpStatus.FORBIDDEN, "没有访问权限，请联系管理员授权");
    }

    /**
     * 请求方式不支持
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public AjaxResult handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求地址'{}',不支持'{}'请求", requestURI, e.getMethod());
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 业务异常
     */
    @ExceptionHandler(ServiceException.class)
    public AjaxResult handleServiceException(ServiceException e, HttpServletRequest request)
    {
        log.error(e.getMessage(), e);
        Integer code = e.getCode();
        return StringUtils.isNotNull(code) ? AjaxResult.error(code, e.getMessage()) : AjaxResult.error(e.getMessage());
    }

    /**
     * 请求路径中缺少必需的路径变量
     */
    @ExceptionHandler(MissingPathVariableException.class)
    public AjaxResult handleMissingPathVariableException(MissingPathVariableException e, HttpServletRequest request)
    {
        String requestURI = request.getRequestURI();
        log.error("请求路径中缺少必需的路径变量'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error(String.format("请求路径中缺少必需的路径变量[%s]", e.getVariableName()));
    }

    /**
     * 请求参数类型不匹配
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public AjaxResult handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e, HttpServletRequest request)
    {
        String requestURI = request != null ? request.getRequestURI() : "";
        log.warn("请求参数类型不匹配'{}', 参数={}", requestURI, e.getName());
        String requiredType = e.getRequiredType() != null ? e.getRequiredType().getSimpleName() : "有效格式";
        return AjaxResult.error(HttpStatus.BAD_REQUEST, String.format("请求参数[%s]类型错误，要求类型：%s", e.getName(), requiredType));
    }

    /**
     * 拦截未知的运行时异常（禁止将堆栈/SQL/内部细节透出给客户端）
     */
    @ExceptionHandler(RuntimeException.class)
    public AjaxResult handleRuntimeException(RuntimeException e, HttpServletRequest request)
    {
        String requestURI = request != null ? request.getRequestURI() : "";
        log.error("请求地址'{}',发生未知异常.", requestURI, e);
        return AjaxResult.error("系统繁忙，请稍后重试");
    }

    /**
     * 系统异常
     */
    @ExceptionHandler(Exception.class)
    public AjaxResult handleException(Exception e, HttpServletRequest request)
    {
        String requestURI = request != null ? request.getRequestURI() : "";
        if ("org.springframework.web.servlet.resource.NoResourceFoundException".equals(e.getClass().getName()))
        {
            log.warn("请求资源不存在'{}': {}", requestURI, e.getMessage());
            return AjaxResult.error(HttpStatus.NOT_FOUND, "请求资源不存在");
        }
        log.error("请求地址'{}',发生系统异常.", requestURI, e);
        return AjaxResult.error("系统繁忙，请稍后重试");
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(BindException.class)
    public AjaxResult handleBindException(BindException e)
    {
        log.warn("参数绑定异常: {}", e.getMessage());
        String message = (e.getAllErrors() != null && !e.getAllErrors().isEmpty() && e.getAllErrors().get(0).getDefaultMessage() != null)
                ? e.getAllErrors().get(0).getDefaultMessage() : "请求参数校验失败";
        return AjaxResult.error(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Object handleMethodArgumentNotValidException(MethodArgumentNotValidException e)
    {
        log.warn("参数校验异常: {}", e.getMessage());
        org.springframework.validation.FieldError fe = e.getBindingResult() != null ? e.getBindingResult().getFieldError() : null;
        String message = (fe != null && fe.getDefaultMessage() != null) ? fe.getDefaultMessage() : "请求参数校验失败";
        return AjaxResult.error(HttpStatus.BAD_REQUEST, message);
    }

    /**
     * 内部认证异常
     */
    @ExceptionHandler(InnerAuthException.class)
    public AjaxResult handleInnerAuthException(InnerAuthException e)
    {
        return AjaxResult.error(e.getMessage());
    }

    /**
     * 演示模式异常
     */
    @ExceptionHandler(DemoModeException.class)
    public AjaxResult handleDemoModeException(DemoModeException e)
    {
        return AjaxResult.error("演示模式，不允许操作");
    }
}

