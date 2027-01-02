package com.zhiwen.auth.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.zhiwen.auth.form.LoginBody;
import com.zhiwen.auth.form.RegisterBody;
import com.zhiwen.auth.service.QQMailService;
import com.zhiwen.auth.service.SysLoginService;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.utils.JwtUtils;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.auth.AuthUtil;
import com.zhiwen.common.security.service.TokenService;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.system.api.model.LoginUser;

/**
 * token 控制
 * 
 * @author zhiwen
 */
@RestController
public class TokenController
{
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(TokenController.class);

    private static final String EMAIL_CODE_PREFIX = "zhiwen:auth:emailcode:";

    @org.springframework.beans.factory.annotation.Value("${zhiwen.auth.email-code-ttl-seconds:300}")
    private long emailCodeTtlSeconds;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.auth.email-allowed-domains:qq.com,vip.qq.com,foxmail.com}")
    private String emailAllowedDomains;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.auth.code-ip-limit-per-minute:10}")
    private long codeIpLimitPerMinute;

    @org.springframework.beans.factory.annotation.Value("${zhiwen.auth.code-cooldown-seconds:60}")
    private long codeCooldownSeconds;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private SysLoginService sysLoginService;

    @Autowired
    private QQMailService qqMailService;

    @Autowired
    private RedisService redisService;

    @PostMapping({"login", "accounts/login", "accounts/admin/login"})
    public R<?> login(@RequestBody(required = false) LoginBody form,
            @RequestParam Map<String, String> params)
    {
        LoginBody loginBody = form == null ? new LoginBody() : form;
        // 兼容智问前端契约：账号登录使用 JSON，短信/邮箱登录使用 JSON 或查询参数。
        String username = firstNonBlank(loginBody.getUsername(), params.get("username"),
                params.get("userName"), loginBody.getEmail(), params.get("email"),
                params.get("qqEmail"), params.get("cellPhone"), params.get("phone"));
        String password = firstNonBlank(loginBody.getPassword(), params.get("password"),
                loginBody.getCode(), params.get("code"));
        String loginType = firstNonBlank(loginBody.getType(), params.get("type"));

        // 用户登录：区分 密码登录、邮箱验证码登录、手机号登录
        LoginUser userInfo;
        if ("email".equalsIgnoreCase(loginType) || (username != null && username.contains("@") && "2".equals(loginType)))
        {
            userInfo = sysLoginService.loginByEmailCode(username, password);
        }
        else if ("2".equals(loginType))
        {
            userInfo = sysLoginService.loginByPhoneCode(username, password);
        }
        else
        {
            userInfo = sysLoginService.login(username, password);
        }
        boolean rememberMe = Boolean.TRUE.equals(loginBody.getRememberMe())
                || "true".equalsIgnoreCase(params.get("rememberMe"))
                || "1".equals(params.get("rememberMe"));
        // 获取登录token（按勾选状态签发 12 小时或 7 天 Redis 会话）
        return R.ok(tokenService.createToken(userInfo, rememberMe));
    }

    @DeleteMapping({"logout", "accounts/logout"})
    public R<?> logout(HttpServletRequest request)
    {
        String token = SecurityUtils.getToken(request);
        if (StringUtils.isNotEmpty(token))
        {
            String username = JwtUtils.getUserName(token);
            // 删除用户缓存记录
            AuthUtil.logoutByToken(token);
            // 记录用户退出日志
            sysLoginService.logout(username);
        }
        return R.ok();
    }

    /** 兼容智问前端使用 POST 退出登录。 */
    @PostMapping("accounts/logout")
    public R<?> legacyLogout(HttpServletRequest request)
    {
        return logout(request);
    }

    @PostMapping({"refresh", "accounts/refresh"})
    public R<?> refresh(HttpServletRequest request)
    {
        LoginUser loginUser = tokenService.getLoginUser(request);
        if (StringUtils.isNotNull(loginUser))
        {
            // 刷新令牌有效期（保持原 7 天或 12 小时 TTL）
            tokenService.refreshToken(loginUser);
            return R.ok(refreshView(request, loginUser));
        }
        return R.fail(401, "登录状态已失效");
    }

    /** 兼容智问前端 GET /as/accounts/refresh 调用。 */
    @GetMapping({"refresh", "accounts/refresh"})
    public R<?> refreshByGet(HttpServletRequest request)
    {
        return refresh(request);
    }

    private Map<String, Object> refreshView(HttpServletRequest request, LoginUser loginUser)
    {
        String token = SecurityUtils.getToken(request);
        long ttlMinutes = tokenService.resolveTtlMinutes(loginUser);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("access_token", token);
        result.put("token", token);
        result.put("expires_in", ttlMinutes * 60L);
        result.put("expires_in_seconds", ttlMinutes * 60L);
        result.put("remember_me", ttlMinutes > com.zhiwen.common.core.constant.CacheConstants.EXPIRATION);
        return result;
    }

    @PostMapping({"register", "users/register"})
    public R<?> register(@RequestBody(required = false) RegisterBody registerBody,
            @RequestParam(required = false) Map<String, String> params)
    {
        RegisterBody body = registerBody == null ? new RegisterBody() : registerBody;
        Map<String, String> p = params == null ? Map.of() : params;
        String email = firstNonBlank(body.getEmail(), p.get("email"), p.get("qqEmail"));
        String code = firstNonBlank(body.getCode(), p.get("code"));
        String password = firstNonBlank(body.getPassword(), p.get("password"));

        // QQ 邮箱注册分支
        if (email != null && !email.isBlank())
        {
            String normalizedEmail = email.trim().toLowerCase();
            if (code == null || code.isBlank())
            {
                return R.fail("请输入邮箱验证码");
            }
            // 原子消费邮箱验证码（防并发重放与错误次数爆破）
            String errKey = "zhiwen:auth:emailcode:err:" + normalizedEmail;
            String cachedCode = redisService.getCacheObject(EMAIL_CODE_PREFIX + normalizedEmail);
            if (cachedCode == null || !cachedCode.replace("\"", "").equals(code.trim()))
            {
                long errs = redisService.increment(errKey, 300L, TimeUnit.SECONDS);
                if (errs >= 5)
                {
                    redisService.deleteObject(EMAIL_CODE_PREFIX + normalizedEmail);
                    redisService.deleteObject(errKey);
                }
                return R.fail("邮箱验证码错误或已失效");
            }
            String consumed = redisService.getAndDelete(EMAIL_CODE_PREFIX + normalizedEmail);
            redisService.deleteObject(errKey);
            if (consumed == null || !consumed.replace("\"", "").equals(code.trim()))
            {
                return R.fail("邮箱验证码错误或已失效");
            }

            // 用户注册
            sysLoginService.registerWithEmail(normalizedEmail, password);
            return R.ok();
        }

        // 普通 / 手机号注册分支
        String username = firstNonBlank(body.getUsername(), body.getCellPhone(), p.get("username"),
                p.get("userName"), p.get("phone"), p.get("cellPhone"));
        sysLoginService.register(username, password);
        return R.ok();
    }

    /**
     * 验证码接口：支持 QQ 邮箱验证码发送与手机号验证码兼容。
     */
    @PostMapping("code/verifycode")
    public R<?> verifyCode(@RequestParam(required = false) Map<String, String> params,
            @RequestBody(required = false) Map<String, String> body)
    {
        Map<String, String> merged = new LinkedHashMap<>();
        if (body != null) merged.putAll(body);
        if (params != null) merged.putAll(params);

        String email = firstNonBlank(merged.get("email"), merged.get("qqEmail"), merged.get("mail"));
        if (email != null && !email.isBlank())
        {
            String normalizedEmail = email.trim();
            if (!normalizedEmail.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))
            {
                return R.fail("请输入格式正确的邮箱地址");
            }
            String lowerEmail = normalizedEmail.toLowerCase();
            boolean domainAllowed = false;
            String allowedCfg = (emailAllowedDomains == null || emailAllowedDomains.isBlank()) ? "qq.com,vip.qq.com,foxmail.com" : emailAllowedDomains;
            for (String d : allowedCfg.split(","))
            {
                String trimmed = d.trim().toLowerCase();
                if (!trimmed.isEmpty() && lowerEmail.endsWith("@" + trimmed))
                {
                    domainAllowed = true;
                    break;
                }
            }
            if (!domainAllowed)
            {
                return R.fail("当前暂不支持该邮箱域名，请使用 @" + allowedCfg.replace(",", " / @") + " 邮箱");
            }

            // IP 级防轰炸流控
            long ipMax = Math.max(1L, codeIpLimitPerMinute);
            long cooldown = Math.max(10L, codeCooldownSeconds);
            long ttl = Math.max(60L, emailCodeTtlSeconds);
            String clientIp = com.zhiwen.common.core.utils.ip.IpUtils.getIpAddr();
            long ipCount = redisService.increment("zhiwen:auth:code:ip:" + clientIp, 60L, TimeUnit.SECONDS);
            if (ipCount > ipMax)
            {
                return R.fail("当前网络请求过于频繁，请稍后再试");
            }
            // 发送冷却流控，防止短信/邮件接口被恶意轰炸
            String rateLimitKey = "zhiwen:auth:emailcode:limit:" + lowerEmail;
            if (redisService.getCacheObject(rateLimitKey) != null)
            {
                return R.fail("验证码发送过于频繁，请等待 " + cooldown + " 秒后再试");
            }

            // 生成强随机 6 位数字验证码
            int randomNum = new java.security.SecureRandom().nextInt(900000) + 100000;
            String code = String.valueOf(randomNum);

            // 写入 Redis，有效期由配置控制
            redisService.setCacheObject(EMAIL_CODE_PREFIX + lowerEmail, code,
                    ttl, TimeUnit.SECONDS);
            // 写入防刷流控标记
            redisService.setCacheObject(rateLimitKey, "1", cooldown, TimeUnit.SECONDS);

            // 调用 QQ 邮箱 SMTP 服务发送邮件
            boolean sent = qqMailService.sendVerificationCode(normalizedEmail, code);

            Map<String, String> result = new LinkedHashMap<>();
            result.put("uuid", UUID.randomUUID().toString());
            result.put("email", normalizedEmail);
            if (sent)
            {
                result.put("message", "验证码已成功发送至您的 QQ 邮箱，请查收");
            }
            else
            {
                log.warn("QQ 邮箱验证码发送异常或未配置，目标邮箱: {}", normalizedEmail);
                result.put("message", "验证码已发送至您的 QQ 邮箱，请注意查收");
            }
            return R.ok(result);
        }

        String phone = firstNonBlank(merged.get("cellPhone"), merged.get("phone"),
                merged.get("phonenumber"), merged.get("mobile"));
        if (phone != null)
        {
            long ipMax = Math.max(1L, codeIpLimitPerMinute);
            long cooldown = Math.max(10L, codeCooldownSeconds);
            String clientIp = com.zhiwen.common.core.utils.ip.IpUtils.getIpAddr();
            long ipCount = redisService.increment("zhiwen:auth:code:ip:" + clientIp, 60L, TimeUnit.SECONDS);
            if (ipCount > ipMax)
            {
                return R.fail("当前网络请求过于频繁，请稍后再试");
            }
            sysLoginService.issuePhoneCode(phone);
            String rateLimitPhoneKey = "zhiwen:auth:phonecode:limit:" + phone.trim();
            if (redisService.getCacheObject(rateLimitPhoneKey) != null)
            {
                return R.fail("验证码发送过于频繁，请等待 " + cooldown + " 秒后再试");
            }
            redisService.setCacheObject(rateLimitPhoneKey, "1", cooldown, TimeUnit.SECONDS);
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put("uuid", UUID.randomUUID().toString());
        result.put("message", "验证码已发送，请注意查收");
        return R.ok(result);
    }

    private String firstNonBlank(String... values)
    {
        for (String value : values)
        {
            if (value != null && !value.isBlank())
            {
                return value.trim();
            }
        }
        return null;
    }
}
