package com.zhiwen.auth.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.concurrent.TimeUnit;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.constant.Constants;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.UserConstants;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.enums.UserStatus;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.text.Convert;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.utils.ip.IpUtils;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.system.api.RemoteUserService;
import com.zhiwen.system.api.domain.SysUser;
import com.zhiwen.system.api.model.LoginUser;

/**
 * 登录校验方法
 *
 * @author zhiwen
 */
@Component
public class SysLoginService
{
    private static final String PHONE_CODE_PREFIX = "zhiwen:auth:verifycode:";
    private static final String EMAIL_CODE_PREFIX = "zhiwen:auth:emailcode:";
    private static final String EMAIL_CODE_ERR_PREFIX = "zhiwen:auth:emailcode:err:";
    private static final int MAX_OTP_ERRORS = 5;
    private static final long PHONE_CODE_TTL_SECONDS = 300L;

    @Value("${zhiwen.auth.sms-demo-enabled:false}")
    private boolean smsDemoEnabled;

    @Autowired
    private RemoteUserService remoteUserService;

    @Autowired
    private SysPasswordService passwordService;

    @Autowired
    private SysRecordLogService recordLogService;

    @Autowired
    private RedisService redisService;

    private final Cache<String, String> blackIpLocalCache = Caffeine.newBuilder()
            .maximumSize(4)
            .expireAfterWrite(30, TimeUnit.SECONDS)
            .build();

    /**
     * 登录
     */
    public LoginUser login(String username, String password)
    {
        // 用户名或密码为空 错误
        if (StringUtils.isAnyBlank(username, password))
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "用户/密码必须填写");
            throw new ServiceException("用户/密码必须填写");
        }
        // 密码如果不在指定范围内 错误
        if (password.length() < UserConstants.PASSWORD_MIN_LENGTH
                || password.length() > UserConstants.PASSWORD_MAX_LENGTH)
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "用户密码不在指定范围");
            throw new ServiceException("用户密码不在指定范围");
        }
        // 用户名不在指定范围内 错误
        if (username.length() < UserConstants.USERNAME_MIN_LENGTH
                || username.length() > UserConstants.USERNAME_MAX_LENGTH)
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "用户名不在指定范围");
            throw new ServiceException("用户名不在指定范围");
        }
        // IP黑名单校验（30s L1 缓存）
        String blackStr = blackIpLocalCache.get(CacheConstants.SYS_LOGIN_BLACKIPLIST,
                k -> {
                    String val = Convert.toStr(redisService.getCacheObject(k));
                    return val != null ? val : "";
                });
        if (IpUtils.isMatchedIp(blackStr, IpUtils.getIpAddr()))
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "很遗憾，访问IP已被列入系统黑名单");
            throw new ServiceException("很遗憾，访问IP已被列入系统黑名单");
        }
        // 查询用户信息
        R<LoginUser> userResult = remoteUserService.getUserInfo(username, SecurityConstants.INNER);

        if (StringUtils.isNull(userResult) || StringUtils.isNull(userResult.getData()))
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "登录用户不存在");
            throw new ServiceException("登录用户：" + username + " 不存在");
        }

        if (R.FAIL == userResult.getCode())
        {
            throw new ServiceException(userResult.getMsg());
        }

        LoginUser userInfo = userResult.getData();
        SysUser user = userResult.getData().getSysUser();
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag()))
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "对不起，您的账号已被删除");
            throw new ServiceException("对不起，您的账号：" + username + " 已被删除");
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus()))
        {
            recordLogService.recordLogininfor(username, Constants.LOGIN_FAIL, "用户已停用，请联系管理员");
            throw new ServiceException("对不起，您的账号：" + username + " 已停用");
        }
        passwordService.validate(userInfo, password);
        recordLogService.recordLogininfor(username, Constants.LOGIN_SUCCESS, "登录成功");
        return userInfo;
    }

    /**
     * 手机号验证码登录（未接入真实短信网关前默认关闭，禁止静态演示码接管账号）。
     */
    public LoginUser loginByPhoneCode(String phone, String code)
    {
        if (!smsDemoEnabled)
        {
            throw new ServiceException("短信验证码登录暂未开放，请使用账号密码或邮箱验证码登录");
        }
        if (StringUtils.isAnyBlank(phone, code))
        {
            recordLogService.recordLogininfor(phone, Constants.LOGIN_FAIL, "手机号/验证码必须填写");
            throw new ServiceException("手机号/验证码必须填写");
        }
        String normalizedPhone = phone.trim();
        String cachedCode = redisService.getAndDelete(PHONE_CODE_PREFIX + normalizedPhone);
        if (StringUtils.isBlank(cachedCode) || !cachedCode.replace("\"", "").equals(code.trim()))
        {
            recordLogService.recordLogininfor(normalizedPhone, Constants.LOGIN_FAIL, "验证码错误或已过期");
            throw new ServiceException("验证码错误或已过期");
        }

        R<LoginUser> userResult = remoteUserService.getUserInfoByPhone(normalizedPhone, SecurityConstants.INNER);
        if (StringUtils.isNull(userResult) || StringUtils.isNull(userResult.getData()))
        {
            recordLogService.recordLogininfor(normalizedPhone, Constants.LOGIN_FAIL, "手机号对应的用户不存在");
            throw new ServiceException("手机号对应的用户不存在");
        }
        if (R.FAIL == userResult.getCode())
        {
            throw new ServiceException(userResult.getMsg());
        }

        LoginUser userInfo = userResult.getData();
        SysUser user = userInfo.getSysUser();
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag()))
        {
            recordLogService.recordLogininfor(normalizedPhone, Constants.LOGIN_FAIL, "账号已删除");
            throw new ServiceException("对不起，您的账号已被删除");
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus()))
        {
            recordLogService.recordLogininfor(normalizedPhone, Constants.LOGIN_FAIL, "用户已停用");
            throw new ServiceException("对不起，您的账号已停用");
        }
        recordLogService.recordLogininfor(normalizedPhone, Constants.LOGIN_SUCCESS, "短信登录成功");
        return userInfo;
    }

    /**
     * 生成并保存手机号验证码（生产默认关闭，仅显式开启演示开关时使用随机 6 位码）。
     */
    public String issuePhoneCode(String phone)
    {
        if (!smsDemoEnabled)
        {
            throw new ServiceException("短信验证码服务暂未开放，请使用邮箱验证码登录");
        }
        if (StringUtils.isBlank(phone))
        {
            throw new ServiceException("手机号不能为空");
        }
        String normalizedPhone = phone.trim();
        String randomCode = String.valueOf(new java.security.SecureRandom().nextInt(900000) + 100000);
        redisService.setCacheObject(PHONE_CODE_PREFIX + normalizedPhone, randomCode,
                PHONE_CODE_TTL_SECONDS, TimeUnit.SECONDS);
        return randomCode;
    }

    public void logout(String loginName)
    {
        recordLogService.recordLogininfor(loginName, Constants.LOGOUT, "退出成功");
    }

    /**
     * 注册
     */
    public void register(String username, String password)
    {
        // 用户名或密码为空 错误
        if (StringUtils.isAnyBlank(username, password))
        {
            throw new ServiceException("用户/密码必须填写");
        }
        if (username.length() < UserConstants.USERNAME_MIN_LENGTH
                || username.length() > UserConstants.USERNAME_MAX_LENGTH)
        {
            throw new ServiceException("账户长度必须在2到" + UserConstants.USERNAME_MAX_LENGTH + "个字符之间");
        }
        if (password.length() < UserConstants.PASSWORD_MIN_LENGTH
                || password.length() > UserConstants.PASSWORD_MAX_LENGTH)
        {
            throw new ServiceException("密码长度必须在5到20个字符之间");
        }

        // 注册用户信息（公开注册一律强制学员类型 "01"，严禁落为系统默认 "00"）
        SysUser sysUser = new SysUser();
        sysUser.setUserName(username);
        sysUser.setUserType("01");
        if (username.contains("@"))
        {
            String prefix = username.substring(0, username.indexOf('@'));
            sysUser.setNickName("QQ用户_" + prefix);
            sysUser.setEmail(username);
        }
        else
        {
            sysUser.setNickName(username);
        }
        sysUser.setPassword(SecurityUtils.encryptPassword(password));
        R<?> registerResult = remoteUserService.registerUserInfo(sysUser, SecurityConstants.INNER);

        if (R.FAIL == registerResult.getCode())
        {
            throw new ServiceException(registerResult.getMsg());
        }
        recordLogService.recordLogininfor(username, Constants.REGISTER, "注册成功");
    }

    /**
     * QQ 邮箱注册
     */
    public void registerWithEmail(String email, String password)
    {
        register(email, password);
    }

    /**
     * 邮箱验证码登录。
     *
     * <p>校验 Redis 中的邮箱验证码；若用户已存在则直接登录；
     * 若用户不存在，自动为该 QQ 邮箱创建学员账号并完成登录。</p>
     */
    public LoginUser loginByEmailCode(String email, String code)
    {
        if (StringUtils.isAnyBlank(email, code))
        {
            recordLogService.recordLogininfor(email, Constants.LOGIN_FAIL, "邮箱/验证码必须填写");
            throw new ServiceException("邮箱/验证码必须填写");
        }
        String normalizedEmail = email.trim().toLowerCase();
        if (!normalizedEmail.matches("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))
        {
            throw new ServiceException("请输入格式正确的邮箱地址");
        }
        String cachedCode = redisService.getCacheObject(EMAIL_CODE_PREFIX + normalizedEmail);
        if (cachedCode == null || !cachedCode.replace("\"", "").equals(code.trim()))
        {
            long errs = redisService.increment(EMAIL_CODE_ERR_PREFIX + normalizedEmail, 300L, TimeUnit.SECONDS);
            if (errs >= MAX_OTP_ERRORS)
            {
                redisService.deleteObject(EMAIL_CODE_PREFIX + normalizedEmail);
                redisService.deleteObject(EMAIL_CODE_ERR_PREFIX + normalizedEmail);
            }
            recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_FAIL, "邮箱验证码错误或已过期");
            throw new ServiceException("邮箱验证码错误或已过期");
        }
        // 原子消费验证码，防止并发重放
        String consumed = redisService.getAndDelete(EMAIL_CODE_PREFIX + normalizedEmail);
        redisService.deleteObject(EMAIL_CODE_ERR_PREFIX + normalizedEmail);
        if (consumed == null || !consumed.replace("\"", "").equals(code.trim()))
        {
            recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_FAIL, "邮箱验证码已被使用或已过期");
            throw new ServiceException("邮箱验证码错误或已过期");
        }

        // 查询用户（selectUserByUserName 已支持匹配 user_name 与 email）
        R<LoginUser> userResult = remoteUserService.getUserInfo(normalizedEmail, SecurityConstants.INNER);
        if (StringUtils.isNull(userResult) || StringUtils.isNull(userResult.getData()))
        {
            // 用户尚未注册，自动为该 QQ 邮箱注册新学员账号
            try
            {
                String initialPwd = "Qq" + (new java.security.SecureRandom().nextInt(900000) + 100000) + "!";
                registerWithEmail(normalizedEmail, initialPwd);
                userResult = remoteUserService.getUserInfo(normalizedEmail, SecurityConstants.INNER);
            }
            catch (Exception e)
            {
                // 若自动注册出现偶发异常，继续向下校验
            }
        }

        if (StringUtils.isNull(userResult) || StringUtils.isNull(userResult.getData()))
        {
            recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_FAIL, "该邮箱对应的用户不存在");
            throw new ServiceException("该邮箱对应的用户不存在");
        }
        if (R.FAIL == userResult.getCode())
        {
            throw new ServiceException(userResult.getMsg());
        }

        LoginUser userInfo = userResult.getData();
        SysUser user = userInfo.getSysUser();
        if (UserStatus.DELETED.getCode().equals(user.getDelFlag()))
        {
            recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_FAIL, "账号已删除");
            throw new ServiceException("对不起，您的账号已被删除");
        }
        if (UserStatus.DISABLE.getCode().equals(user.getStatus()))
        {
            recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_FAIL, "用户已停用");
            throw new ServiceException("对不起，您的账号已停用");
        }
        recordLogService.recordLogininfor(normalizedEmail, Constants.LOGIN_SUCCESS, "邮箱验证码登录成功");
        return userInfo;
    }
}
