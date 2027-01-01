package com.zhiwen.system.controller;

import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.zhiwen.common.core.constant.UserConstants;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.log.annotation.Log;
import com.zhiwen.common.log.enums.BusinessType;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.system.domain.SysMenu;
import com.zhiwen.system.service.ISysMenuService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.TimeUnit;

/**
 * 菜单信息
 *
 * @author zhiwen
 */
@RestController
@RequestMapping("/menu")
public class SysMenuController extends BaseController
{
    private final Cache<String, List<SysMenu>> menuL1Cache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(5, TimeUnit.SECONDS).build();
    @Autowired
    private ISysMenuService menuService;

    /**
     * 获取菜单列表
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    @RequiresPermissions("system:menu:list")
    @GetMapping("/list")
    public AjaxResult list(SysMenu menu)
    {
        Long userId = SecurityUtils.getUserId();
        boolean isSimpleQuery = (menu == null || (menu.getMenuName() == null && menu.getStatus() == null && menu.getVisible() == null));
        String cacheKey = "sys:menu:list:" + (userId != null ? userId : 0L);
        if (isSimpleQuery) {
            List<SysMenu> l1Cached = menuL1Cache.getIfPresent(cacheKey);
            if (l1Cached != null) return success(l1Cached);
            if (redisService != null) {
                List<SysMenu> cached = redisService.getCacheObject(cacheKey);
                if (cached != null && !cached.isEmpty()) {
                    menuL1Cache.put(cacheKey, cached);
                    return success(cached);
                }
            }
        }
        List<SysMenu> menus = menuService.selectMenuList(menu, userId);
        if (isSimpleQuery && redisService != null && menus != null && !menus.isEmpty()) {
            redisService.setCacheObject(cacheKey, menus, 10L, java.util.concurrent.TimeUnit.MINUTES);
        }
        if (isSimpleQuery && menus != null) menuL1Cache.put(cacheKey, menus);
        return success(menus);
    }

    /**
     * 根据菜单编号获取详细信息
     */
    @RequiresPermissions("system:menu:query")
    @GetMapping(value = "/{menuId}")
    public AjaxResult getInfo(@PathVariable Long menuId)
    {
        return success(menuService.selectMenuById(menuId));
    }

    /**
     * 获取菜单下拉树列表
     */
    @RequiresPermissions("system:menu:list")
    @GetMapping("/treeselect")
    public AjaxResult treeselect(SysMenu menu)
    {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuList(menu, userId);
        return success(menuService.buildMenuTreeSelect(menus));
    }

    /**
     * 加载对应角色菜单列表树
     */
    @RequiresPermissions("system:role:query")
    @GetMapping(value = "/roleMenuTreeselect/{roleId}")
    public AjaxResult roleMenuTreeselect(@PathVariable("roleId") Long roleId)
    {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuList(userId);
        AjaxResult ajax = AjaxResult.success();
        ajax.put("checkedKeys", menuService.selectMenuListByRoleId(roleId));
        ajax.put("menus", menuService.buildMenuTreeSelect(menus));
        return ajax;
    }

    /**
     * 新增菜单
     */
    @RequiresPermissions("system:menu:add")
    @Log(title = "菜单管理", businessType = BusinessType.INSERT)
    @PostMapping
    public AjaxResult add(@Validated @RequestBody SysMenu menu)
    {
        if (!menuService.checkMenuNameUnique(menu))
        {
            return error("新增菜单'" + menu.getMenuName() + "'失败，菜单名称已存在");
        }
        else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StringUtils.ishttp(menu.getPath()))
        {
            return error("新增菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头");
        }
        menu.setCreateBy(SecurityUtils.getUsername());
        int rows = menuService.insertMenu(menu);
        if (rows > 0) invalidateMenuCaches();
        return toAjax(rows);
    }

    /**
     * 修改菜单
     */
    @RequiresPermissions("system:menu:edit")
    @Log(title = "菜单管理", businessType = BusinessType.UPDATE)
    @PutMapping
    public AjaxResult edit(@Validated @RequestBody SysMenu menu)
    {
        if (!menuService.checkMenuNameUnique(menu))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，菜单名称已存在");
        }
        else if (UserConstants.YES_FRAME.equals(menu.getIsFrame()) && !StringUtils.ishttp(menu.getPath()))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，地址必须以http(s)://开头");
        }
        else if (menu.getMenuId().equals(menu.getParentId()))
        {
            return error("修改菜单'" + menu.getMenuName() + "'失败，上级菜单不能选择自己");
        }
        menu.setUpdateBy(SecurityUtils.getUsername());
        int rows = menuService.updateMenu(menu);
        if (rows > 0) invalidateMenuCaches();
        return toAjax(rows);
    }

    /**
     * 删除菜单
     */
    @RequiresPermissions("system:menu:remove")
    @Log(title = "菜单管理", businessType = BusinessType.DELETE)
    @DeleteMapping("/{menuId}")
    public AjaxResult remove(@PathVariable("menuId") Long menuId)
    {
        if (menuService.hasChildByMenuId(menuId))
        {
            return warn("存在子菜单,不允许删除");
        }
        if (menuService.checkMenuExistRole(menuId))
        {
            return warn("菜单已分配,不允许删除");
        }
        int rows = menuService.deleteMenuById(menuId);
        if (rows > 0) invalidateMenuCaches();
        return toAjax(rows);
    }

    private void invalidateMenuCaches() {
        menuL1Cache.invalidateAll();
        if (redisService != null) {
            try {
                java.util.Collection<String> keys = redisService.scanKeys("sys:menu:list:*", 500);
                if (keys != null && !keys.isEmpty()) redisService.deleteObject(keys);
            } catch (Exception ignored) {}
        }
    }

    /**
     * 获取路由信息
     *
     * @return 路由信息
     */
    @GetMapping("getRouters")
    public AjaxResult getRouters()
    {
        Long userId = SecurityUtils.getUserId();
        List<SysMenu> menus = menuService.selectMenuTreeByUserId(userId);
        return success(menuService.buildMenus(menus));
    }
}
