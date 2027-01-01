package com.zhiwen.common.redis.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.web.page.TableDataInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * 全局 HTTP 读请求 L1 本地缓存抽象模板 (Template Method Pattern)
 * <p>统一封装 Caffeine L1 缓存拦截器（HIT-L1 短路返回 + 写操作 2xx 自动全量失效）
 * 及 ResponseBodyAdvice 回填逻辑；各微服务只需覆写 {@link #resolveCacheKey(HttpServletRequest)} 声明缓存隔离策略。</p>
 */
public abstract class AbstractL1HttpCacheConfig implements WebMvcConfigurer {

    protected final Cache<String, String> l1Cache;

    protected AbstractL1HttpCacheConfig() {
        this(2000, 15);
    }

    protected AbstractL1HttpCacheConfig(long maximumSize, long expireSeconds) {
        this.l1Cache = Caffeine.newBuilder()
                .maximumSize(maximumSize)
                .expireAfterWrite(expireSeconds, TimeUnit.SECONDS)
                .build();
    }

    public Cache<String, String> getL1Cache() {
        return l1Cache;
    }

    /**
     * 子类定制缓存键策略：返回 null 表示跳过 L1 缓存
     */
    protected abstract String resolveCacheKey(HttpServletRequest request);

    /**
     * 工具方法：构造基础 URI + Query 缓存键（非 GET 请求直接返回 null）
     */
    protected static String baseGetKey(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return null;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return null;
        }
        String query = request.getQueryString();
        return uri + (query != null ? "?" + query : "");
    }

    /**
     * 工具方法：判断当前请求是否未携带任何登录身份头（仅纯匿名请求允许命中无用户态的共享缓存）
     */
    protected static boolean isAnonymousRequest(HttpServletRequest request) {
        String uid = request.getHeader("user_id");
        String auth = request.getHeader("Authorization");
        return (uid == null || uid.isBlank()) && (auth == null || auth.isBlank());
    }

    /**
     * 工具方法：为包含用户私有状态的接口追加用户隔离后缀
     *
     * @param requireIdentity 为 true 时若无 user_id 与 Authorization 则返回 null（禁止匿名共享私有接口）
     */
    protected static String appendUserKey(String key, HttpServletRequest request,
                                          int authSuffixLen, boolean requireIdentity) {
        String uid = request.getHeader("user_id");
        String auth = request.getHeader("Authorization");
        if (uid != null && !uid.isBlank()) {
            return key + ":u=" + uid;
        }
        if (auth != null && !auth.isBlank()) {
            return key + ":auth=" + (auth.length() > authSuffixLen
                    ? auth.substring(auth.length() - authSuffixLen)
                    : auth);
        }
        return requireIdentity ? null : key;
    }

    /**
     * 判断响应体是否属于可安全缓存的成功 JSON 载荷（严禁缓存二进制/流式下载与业务异常响应）
     */
    private static boolean isCacheableJsonBody(Object body, MediaType contentType, ServerHttpResponse response) {
        if (body == null
                || body instanceof byte[]
                || body instanceof Resource
                || body instanceof StreamingResponseBody
                || body instanceof InputStream) {
            return false;
        }
        if (contentType != null && !contentType.isCompatibleWith(MediaType.APPLICATION_JSON)) {
            return false;
        }
        if (response.getHeaders().containsKey(HttpHeaders.CONTENT_DISPOSITION)) {
            return false;
        }
        if (response instanceof ServletServerHttpResponse servletResp
                && servletResp.getServletResponse().getStatus() != HttpServletResponse.SC_OK) {
            return false;
        }
        if (body instanceof R<?> r) {
            return r.getCode() == R.SUCCESS;
        }
        if (body instanceof TableDataInfo table) {
            return table.getCode() == 200;
        }
        if (body instanceof Map<?, ?> map && map.containsKey("code")) {
            return Objects.equals(String.valueOf(map.get("code")), "200");
        }
        return true;
    }

    /**
     * 子类可覆写：判断写操作完成后是否需要失效 L1 缓存（默认跳过只读型 POST 推演/校验/流接口）
     */
    protected boolean shouldInvalidateOnWrite(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return true;
        }
        return !uri.contains("/stream/")
                && !uri.contains("/recommend")
                && !uri.contains("/validate-dag")
                && !uri.contains("/evaluate");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                if (isPrivilegedHandler(handler)) {
                    request.setAttribute("zw.l1.skip", Boolean.TRUE);
                    return true;
                }
                String key = resolveCacheKey(request);
                if (key != null) {
                    String cached = l1Cache.getIfPresent(key);
                    if (cached != null) {
                        response.setContentType("application/json;charset=UTF-8");
                        response.setHeader("X-Cache", "HIT-L1");
                        response.getWriter().write(cached);
                        return false;
                    }
                }
                return true;
            }

            @Override
            public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
                String method = request.getMethod();
                if ("POST".equalsIgnoreCase(method) || "PUT".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method)) {
                    if (response.getStatus() >= 200 && response.getStatus() < 300 && shouldInvalidateOnWrite(request)) {
                        l1Cache.invalidateAll();
                    }
                }
            }
        }).addPathPatterns("/**");
    }

    /**
     * 检查目标处理器是否带有权限或角色鉴权注解：若有则跳过 Pre-AOP L1 缓存短路，避免绕过 RBAC 校验
     */
    private static boolean isPrivilegedHandler(Object handler) {
        if (!(handler instanceof org.springframework.web.method.HandlerMethod hm)) {
            return false;
        }
        return hasAuthAnnotation(hm.getMethod()) || hasAuthAnnotation(hm.getBeanType());
    }

    private static boolean hasAuthAnnotation(java.lang.reflect.AnnotatedElement el) {
        if (el == null) {
            return false;
        }
        for (java.lang.annotation.Annotation ann : el.getAnnotations()) {
            String name = ann.annotationType().getName();
            if ("com.zhiwen.common.security.annotation.RequiresPermissions".equals(name)
                    || "com.zhiwen.common.security.annotation.RequiresRoles".equals(name)
                    || "com.zhiwen.common.security.annotation.InnerAuth".equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 可复用响应体回填 Advice 基类，各服务子配置仅需 1 行 @ControllerAdvice 子类绑定即可生效
     */
    public abstract static class AbstractL1HttpCacheAdvice implements ResponseBodyAdvice<Object> {

        private final AbstractL1HttpCacheConfig owner;

        @Autowired
        private ObjectMapper objectMapper;

        protected AbstractL1HttpCacheAdvice(AbstractL1HttpCacheConfig owner) {
            this.owner = owner;
        }

        @Override
        public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
            return true;
        }

        @Override
        public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                      Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                      ServerHttpRequest request, ServerHttpResponse response) {
            if (isCacheableJsonBody(body, selectedContentType, response)
                    && request instanceof ServletServerHttpRequest servletReq) {
                HttpServletRequest rawReq = servletReq.getServletRequest();
                if (Boolean.TRUE.equals(rawReq.getAttribute("zw.l1.skip"))) {
                    return body;
                }
                String key = owner.resolveCacheKey(rawReq);
                if (key != null) {
                    try {
                        String json = (body instanceof String str) ? str : objectMapper.writeValueAsString(body);
                        owner.l1Cache.put(key, json);
                    } catch (Exception ignored) {
                    }
                }
            }
            return body;
        }
    }
}
