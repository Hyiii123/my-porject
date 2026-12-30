package com.zhiwen.monolith.feign;

import com.zhiwen.common.core.domain.R;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.system.api.RemoteUserService;
import com.zhiwen.system.api.domain.SysUser;
import com.zhiwen.system.api.model.LoginUser;
import com.zhiwen.system.service.ISysConfigService;
import com.zhiwen.system.service.ISysPermissionService;
import com.zhiwen.system.service.ISysUserService;
import java.util.Set;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

/**
 * RemoteUserService 进程内零网络开销实现（直接委派系统领域 Service）。
 */
@Primary
@Service
public class LocalRemoteUserService implements RemoteUserService {

    private final ISysUserService userService;
    private final ISysPermissionService permissionService;
    private final ISysConfigService configService;

    public LocalRemoteUserService(
            @Lazy ISysUserService userService,
            @Lazy ISysPermissionService permissionService,
            @Lazy ISysConfigService configService) {
        this.userService = userService;
        this.permissionService = permissionService;
        this.configService = configService;
    }

    @Override
    public R<LoginUser> getUserInfo(String username, String source) {
        SysUser sysUser = userService.selectUserByUserName(username);
        if (StringUtils.isNull(sysUser)) {
            return R.fail("用户名或密码错误");
        }
        return buildLoginUser(sysUser);
    }

    @Override
    public R<LoginUser> getUserInfoByPhone(String phone, String source) {
        SysUser phoneUser = userService.selectUserByPhone(phone);
        if (StringUtils.isNull(phoneUser) || phoneUser.getUserId() == null) {
            return R.fail("手机号对应的用户不存在");
        }
        SysUser sysUser = userService.selectUserById(phoneUser.getUserId());
        if (StringUtils.isNull(sysUser)) {
            return R.fail("手机号对应的用户不存在");
        }
        return buildLoginUser(sysUser);
    }

    @Override
    public R<Boolean> registerUserInfo(SysUser sysUser, String source) {
        String username = sysUser.getUserName();
        if (!("true".equals(configService.selectConfigByKey("sys.account.registerUser")))) {
            return R.fail("当前系统没有开启注册功能！");
        }
        if (!userService.checkUserNameUnique(sysUser)) {
            return R.fail("保存用户'" + username + "'失败，注册账号已存在");
        } else if (StringUtils.isNotEmpty(sysUser.getEmail()) && !userService.checkEmailUnique(sysUser)) {
            return R.fail("保存用户'" + username + "'失败，注册邮箱已存在");
        }
        return R.ok(userService.registerUser(sysUser));
    }

    private R<LoginUser> buildLoginUser(SysUser sysUser) {
        Set<String> roles = permissionService.getRolePermission(sysUser);
        Set<String> permissions = permissionService.getMenuPermission(sysUser);
        LoginUser loginUser = new LoginUser();
        loginUser.setUserid(sysUser.getUserId());
        loginUser.setUsername(sysUser.getUserName());
        loginUser.setPassword(sysUser.getPassword());
        loginUser.setSysUser(sysUser);
        loginUser.setRoles(roles);
        loginUser.setPermissions(permissions);
        return R.ok(loginUser);
    }
}
