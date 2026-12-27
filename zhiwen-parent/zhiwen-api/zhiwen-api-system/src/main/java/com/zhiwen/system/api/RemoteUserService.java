package com.zhiwen.system.api;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.ServiceNameConstants;
import com.zhiwen.common.core.domain.R;
import com.zhiwen.system.api.domain.SysUser;
import com.zhiwen.system.api.factory.RemoteUserFallbackFactory;
import com.zhiwen.system.api.model.LoginUser;

/**
 * 用户服务
 *
 * @author zhiwen
 */
@FeignClient(contextId = "remoteUserService", value = ServiceNameConstants.SYSTEM_SERVICE, fallbackFactory = RemoteUserFallbackFactory.class)
public interface RemoteUserService
{
    /**
     * 通过用户名查询用户信息
     *
     * @param username 用户名
     * @param source 请求来源
     * @return 结果
     */
    @GetMapping("/user/info/{username}")
    public R<LoginUser> getUserInfo(@PathVariable("username") String username, @RequestHeader(SecurityConstants.FROM_SOURCE) String source);

    /**
     * 通过手机号查询用户信息，供本地演示短信登录使用。
     *
     * <p>手机号登录不能把手机号直接当作用户名查询，否则会在用户表中查不到
     * 真实账号；单独的内部接口只对认证服务开放，不改变对外用户接口。</p>
     */
    @GetMapping("/user/info/phone/{phone}")
    public R<LoginUser> getUserInfoByPhone(@PathVariable("phone") String phone,
            @RequestHeader(SecurityConstants.FROM_SOURCE) String source);

    /**
     * 注册用户信息
     *
     * @param sysUser 用户信息
     * @param source 请求来源
     * @return 结果
     */
    @PostMapping("/user/register")
    public R<Boolean> registerUserInfo(@RequestBody SysUser sysUser, @RequestHeader(SecurityConstants.FROM_SOURCE) String source);
}
