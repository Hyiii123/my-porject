package com.zhiwen.system.controller;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zhiwen.common.core.constant.CacheConstants;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.log.annotation.Log;
import com.zhiwen.common.log.enums.BusinessType;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.system.api.model.LoginUser;
import com.zhiwen.system.domain.SysUserOnline;
import com.zhiwen.system.service.ISysUserOnlineService;

/**
 * 在线用户监控
 *
 * @author zhiwen
 */
@RestController
@RequestMapping("/online")
public class SysUserOnlineController extends BaseController
{
    @Autowired
    private ISysUserOnlineService userOnlineService;

    @Autowired
    private RedisService redisService;

    @Autowired
    private com.zhiwen.common.security.service.TokenService tokenService;

    @RequiresPermissions("monitor:online:list")
    @GetMapping("/list")
    public TableDataInfo list(String ipaddr, String userName)
    {
        boolean isSimple = (StringUtils.isEmpty(ipaddr) && StringUtils.isEmpty(userName));
        String cacheKey = "monitor:online:list:cached";
        if (isSimple && redisService != null) {
            List<SysUserOnline> cached = redisService.getCacheObject(cacheKey);
            if (cached != null) {
                return getDataTable(cached);
            }
        }
        List<String> keys = redisService.scanKeys(CacheConstants.LOGIN_TOKEN_KEY + "*", 500);
        List<Object> users = redisService.multiGet(keys);
        List<SysUserOnline> userOnlineList = new ArrayList<SysUserOnline>();
        for (Object obj : users)
        {
            if (!(obj instanceof LoginUser user)) continue;
            if (StringUtils.isNotEmpty(ipaddr) && StringUtils.isNotEmpty(userName))
            {
                userOnlineList.add(userOnlineService.selectOnlineByInfo(ipaddr, userName, user));
            }
            else if (StringUtils.isNotEmpty(ipaddr))
            {
                userOnlineList.add(userOnlineService.selectOnlineByIpaddr(ipaddr, user));
            }
            else if (StringUtils.isNotEmpty(userName))
            {
                userOnlineList.add(userOnlineService.selectOnlineByUserName(userName, user));
            }
            else
            {
                userOnlineList.add(userOnlineService.loginUserToUserOnline(user));
            }
        }
        Collections.reverse(userOnlineList);
        userOnlineList.removeAll(Collections.singleton(null));
        if (isSimple && redisService != null && !userOnlineList.isEmpty()) {
            redisService.setCacheObject(cacheKey, userOnlineList, 10L, java.util.concurrent.TimeUnit.SECONDS);
        }
        return getDataTable(userOnlineList);
    }

    /**
     * 强退用户（同步删除 Redis 并广播 Pub/Sub 实时踢下线）
     */
    @RequiresPermissions("monitor:online:forceLogout")
    @Log(title = "在线用户", businessType = BusinessType.FORCE)
    @DeleteMapping("/{tokenId}")
    public AjaxResult forceLogout(@PathVariable String tokenId)
    {
        tokenService.evictAndPublish(CacheConstants.LOGIN_TOKEN_KEY + tokenId);
        redisService.deleteObject("monitor:online:list:cached");
        return success();
    }
}
