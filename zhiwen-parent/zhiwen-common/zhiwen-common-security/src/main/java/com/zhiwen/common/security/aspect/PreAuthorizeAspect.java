package com.zhiwen.common.security.aspect;

import java.lang.reflect.Method;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.common.security.annotation.RequiresRoles;
import com.zhiwen.common.security.auth.AuthUtil;

/**
 * 基于 Spring Aop 的注解鉴权（同时支持方法级与类级 @RequiresLogin / @RequiresRoles / @RequiresPermissions）
 *
 * @author kong
 */
@Aspect
@Component
public class PreAuthorizeAspect
{
    public PreAuthorizeAspect()
    {
    }

    /**
     * 定义AOP签名 (切入所有使用方法级或类级鉴权注解的控制器/服务)
     */
    public static final String POINTCUT_SIGN = "@annotation(com.zhiwen.common.security.annotation.RequiresLogin) || "
            + "@within(com.zhiwen.common.security.annotation.RequiresLogin) || "
            + "@annotation(com.zhiwen.common.security.annotation.RequiresPermissions) || "
            + "@within(com.zhiwen.common.security.annotation.RequiresPermissions) || "
            + "@annotation(com.zhiwen.common.security.annotation.RequiresRoles) || "
            + "@within(com.zhiwen.common.security.annotation.RequiresRoles)";

    @Pointcut(POINTCUT_SIGN)
    public void pointcut()
    {
    }

    @Around("pointcut()")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable
    {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Object target = joinPoint.getTarget();
        Class<?> targetClass = target != null ? AopUtils.getTargetClass(target) : signature.getDeclaringType();
        Method targetMethod = targetClass != null
                ? AopUtils.getMostSpecificMethod(signature.getMethod(), targetClass)
                : signature.getMethod();
        checkMethodAnnotation(targetMethod, targetClass);
        return joinPoint.proceed();
    }

    /**
     * 兼容单参签名
     */
    public void checkMethodAnnotation(Method method)
    {
        checkMethodAnnotation(method, method != null ? method.getDeclaringClass() : null);
    }

    /**
     * 对 Method 及其所属类进行合并注解检查（方法级优先，缺失时回退类级）
     */
    public void checkMethodAnnotation(Method method, Class<?> targetClass)
    {
        RequiresLogin requiresLogin = method != null
                ? AnnotatedElementUtils.findMergedAnnotation(method, RequiresLogin.class) : null;
        if (requiresLogin == null && targetClass != null)
        {
            requiresLogin = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequiresLogin.class);
        }
        if (requiresLogin != null)
        {
            AuthUtil.checkLogin();
        }

        RequiresRoles requiresRoles = method != null
                ? AnnotatedElementUtils.findMergedAnnotation(method, RequiresRoles.class) : null;
        if (requiresRoles == null && targetClass != null)
        {
            requiresRoles = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequiresRoles.class);
        }
        if (requiresRoles != null)
        {
            AuthUtil.checkRole(requiresRoles);
        }

        RequiresPermissions requiresPermissions = method != null
                ? AnnotatedElementUtils.findMergedAnnotation(method, RequiresPermissions.class) : null;
        if (requiresPermissions == null && targetClass != null)
        {
            requiresPermissions = AnnotatedElementUtils.findMergedAnnotation(targetClass, RequiresPermissions.class);
        }
        if (requiresPermissions != null)
        {
            AuthUtil.checkPermi(requiresPermissions);
        }
    }
}
