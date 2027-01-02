package com.zhiwen.system.controller;

import com.github.pagehelper.PageInfo;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.core.web.page.TableDataInfo;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.utils.StringUtils;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.annotation.RequiresPermissions;
import com.zhiwen.common.security.auth.AuthUtil;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.education.api.RemoteTeacherProfileService;
import com.zhiwen.system.api.domain.SysRole;
import com.zhiwen.system.api.domain.SysUser;
import com.zhiwen.system.service.ISysRoleService;
import com.zhiwen.system.service.ISysUserService;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Map;
import java.util.Objects;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.concurrent.TimeUnit;


/**
 * 智问学伴旧用户接口适配层。
 *
 * <p>智问前端沿用了 /us/users、/us/students 等路径，而若依系统服务的
 * 原生路径是 /user。这里仅做协议和字段转换，底层仍复用若依用户、角色服务，
 * 不新增第二套用户表。</p>
 */
@RestController
public class LegacyZhiwenUserController extends BaseController {

    private final Cache<Long, Map<String, Object>> userProfileLocalCache = Caffeine.newBuilder()
            .maximumSize(5000)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build();

    private final Cache<String, TableDataInfo> userPageLocalCache = Caffeine.newBuilder()
            .maximumSize(500)
            .expireAfterWrite(15, TimeUnit.SECONDS)
            .build();


    @Autowired
    private ISysUserService userService;

    @Autowired
    private ISysRoleService roleService;

    @Autowired
    private RemoteTeacherProfileService teacherProfileService;

    @Autowired(required = false)
    private com.zhiwen.common.redis.service.RedisService redisService;

    @Autowired
    private com.zhiwen.common.security.service.TokenService tokenService;

    @Autowired(required = false)
    private com.zhiwen.system.service.ISysConfigService configService;

    private String resolveInitPasswordOrGenerate() {
        if (configService != null) {
            String cfg = configService.selectConfigByKey("sys.user.initPassword");
            if (StringUtils.isNotEmpty(cfg) && cfg.trim().length() >= 8) {
                return cfg.trim();
            }
        }
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#$%";
        java.security.SecureRandom sr = new java.security.SecureRandom();
        StringBuilder sb = new StringBuilder(12);
        for (int i = 0; i < 12; i++) {
            sb.append(chars.charAt(sr.nextInt(chars.length())));
        }
        return sb.toString();
    }

    @RequiresLogin
    @GetMapping("/users/me")
    public AjaxResult currentUser() {
        Long userId = SecurityUtils.getUserId();
        if (userId == null) {
            return error("当前登录用户不存在");
        }
        Map<String, Object> cached = userProfileLocalCache.get(userId, uid -> {
            SysUser user = userService.selectUserById(uid);
            return user == null ? null : toView(user);
        });
        if (cached == null) {
            return error("当前登录用户不存在");
        }
        return success(cached);
    }

    @RequiresPermissions("system:user:list")
    @GetMapping({"/users", "/users/"})
    public TableDataInfo users(SysUser query, @RequestParam(required = false) String type,
                              @RequestParam(defaultValue = "1") int pageNum,
                              @RequestParam(defaultValue = "10") int pageSize) {
        applyLegacyType(query, type);
        return loadPagedUsers(query, "sys:user:legacy:page:" + type, pageNum, pageSize);
    }

    @RequiresPermissions("system:user:list")
    @GetMapping({"/students/page", "/teachers/page", "/staffs/page"})
    public TableDataInfo roleUsers(SysUser query, HttpServletRequest request,
                                  @RequestParam(defaultValue = "1") int pageNum,
                                  @RequestParam(defaultValue = "10") int pageSize) {
        String path = request.getRequestURI();
        String roleBucket;
        if (path.endsWith("/students/page")) {
            query.setUserType("01");
            roleBucket = "students";
        } else if (path.endsWith("/teachers/page")) {
            query.setUserType("02");
            roleBucket = "teachers";
        } else {
            query.setUserType("03");
            roleBucket = "staffs";
        }
        normalizeLegacyStatus(query);
        return loadPagedUsers(query, "sys:user:role:page:" + roleBucket, pageNum, pageSize);
    }

    private TableDataInfo loadPagedUsers(SysUser query, String cachePrefix, int pageNum, int pageSize) {
        Long callerId = SecurityUtils.getUserId();
        boolean isAdminCaller = SecurityUtils.isAdmin(callerId);
        int safePageNum = Math.max(1, pageNum);
        int safePageSize = Math.min(Math.max(1, pageSize), 100);
        String cacheKey = null;
        if (isAdminCaller && redisService != null && !StringUtils.isNotEmpty(query.getUserName())
                && !StringUtils.isNotEmpty(query.getNickName()) && !StringUtils.isNotEmpty(query.getPhonenumber())) {
            cacheKey = cachePrefix + ":admin:" + query.getStatus() + ":" + safePageNum + ":" + safePageSize;
            TableDataInfo l1Hit = userPageLocalCache.getIfPresent(cacheKey);
            if (l1Hit != null) {
                return l1Hit;
            }
            try {
                TableDataInfo cached = parseCachedTable(redisService.getCacheObject(cacheKey));
                if (cached != null && cached.getRows() != null && !cached.getRows().isEmpty()) {
                    userPageLocalCache.put(cacheKey, cached);
                    return cached;
                }
            } catch (Exception ignored) {
            }
        }
        com.github.pagehelper.PageHelper.startPage(safePageNum, safePageSize);
        TableDataInfo result = table(userService.selectUserList(query));
        if (cacheKey != null && result.getRows() != null && !result.getRows().isEmpty()) {
            userPageLocalCache.put(cacheKey, result);
            if (redisService != null) {
                try {
                    redisService.setCacheObject(cacheKey, com.alibaba.fastjson2.JSON.toJSONString(result), 120L, TimeUnit.SECONDS);
                } catch (Exception ignored) {
                }
            }
        }
        return result;
    }

    private void invalidateUserCaches(Long... userIds) {
        if (userIds != null) {
            for (Long id : userIds) {
                if (id != null) {
                    userProfileLocalCache.invalidate(id);
                }
            }
        }
        userPageLocalCache.invalidateAll();
        if (redisService != null) {
            try {
                java.util.Collection<String> pageKeys = redisService.scanKeys("sys:user:*:page:*", 200);
                if (pageKeys != null && !pageKeys.isEmpty()) {
                    redisService.deleteObject(pageKeys);
                }
            } catch (Exception ignored) {
            }
        }
    }

    @RequiresPermissions("system:user:query")
    @GetMapping("/users/{userId}")
    public AjaxResult user(@PathVariable Long userId) {
        userService.checkUserDataScope(userId);
        SysUser value = userService.selectUserById(userId);
        return value == null ? error("用户不存在") : success(toView(value));
    }

    @RequiresPermissions("system:user:add")
    @PostMapping("/users")
    public AjaxResult add(@RequestBody Map<String, Object> body) {
        SysUser user = fromBody(body);
        if (!SecurityUtils.isAdmin(SecurityUtils.getUserId())) {
            user.setRoleIds(stripAdminRole(user.getRoleIds()));
            if ("00".equals(user.getUserType())) {
                return error("无权创建系统管理员类型用户");
            }
        }
        String generatedPwd = null;
        if (user.getPassword() == null || user.getPassword().isBlank()) {
            generatedPwd = resolveInitPasswordOrGenerate();
            user.setPassword(generatedPwd);
        }
        user.setPassword(SecurityUtils.encryptPassword(user.getPassword()));
        user.setCreateBy(SecurityUtils.getUsername());
        int rows = userService.insertUser(user);
        if (rows > 0) {
            invalidateUserCaches(user.getUserId());
            syncTeacherProfile(user, body);
            if (generatedPwd != null) {
                return AjaxResult.success("用户已创建，初始密码请妥善告知用户（仅本次返回）", Map.of("tempPassword", generatedPwd));
            }
        }
        return toAjax(rows);
    }

    @RequiresPermissions("system:user:edit")
    @PutMapping({"/users", "/users/{userId}"})
    public AjaxResult edit(@PathVariable(required = false) Long userId,
            @RequestBody Map<String, Object> body) {
        SysUser user = fromBody(body);
        if (userId != null) {
            user.setUserId(userId);
        }
        if (user.getUserId() == null) {
            user.setUserId(SecurityUtils.getUserId());
        }
        if (user.getUserId() == null) {
            return error("用户编号不能为空");
        }
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(user.getUserId());
        if (!SecurityUtils.isAdmin(SecurityUtils.getUserId()) && hasRoleAssignment(body)) {
            user.setRoleIds(stripAdminRole(user.getRoleIds()));
        }
        // 禁止经编辑接口直接覆盖原始明文密码
        user.setPassword(null);
        SysUser existing = userService.selectUserById(user.getUserId());
        if (existing != null && user.getUserType() == null) user.setUserType(existing.getUserType());
        if (!SecurityUtils.isAdmin(SecurityUtils.getUserId()) && "00".equals(user.getUserType())) {
            user.setUserType(existing != null ? existing.getUserType() : "01");
        }
        user.setUpdateBy(SecurityUtils.getUsername());
        int rows = hasRoleAssignment(body)
                ? userService.updateUser(user)
                : userService.updateUserProfile(user);
        if (rows > 0) {
            invalidateUserCaches(user.getUserId());
            syncTeacherProfile(user, body);
        }
        return toAjax(rows);
    }

    private Long[] stripAdminRole(Long[] roleIds) {
        if (roleIds == null) return null;
        return Arrays.stream(roleIds).filter(id -> id != null && !Long.valueOf(1L).equals(id)).toArray(Long[]::new);
    }

    @RequiresPermissions("system:user:remove")
    @DeleteMapping("/users/{userIds}")
    public AjaxResult remove(@PathVariable String userIds) {
        Long[] ids = Arrays.stream(userIds.split(","))
                .map(this::parseLong)
                .filter(value -> value != null)
                .toArray(Long[]::new);
        if (ids.length == 0 || Arrays.asList(ids).contains(SecurityUtils.getUserId())) {
            return error("用户编号无效或不能删除当前用户");
        }
        for (Long id : ids) {
            SysUser check = new SysUser();
            check.setUserId(id);
            userService.checkUserAllowed(check);
            userService.checkUserDataScope(id);
        }
        List<Long> teacherIds = Arrays.stream(ids)
                .map(userService::selectUserById)
                .filter(user -> user != null && "02".equals(user.getUserType()))
                .map(SysUser::getUserId)
                .toList();
        int rows = userService.deleteUserByIds(ids);
        if (rows > 0) {
            invalidateUserCaches(ids);
            Arrays.stream(ids).forEach(tokenService::revokeAllUserTokens);
            teacherIds.forEach(this::deleteTeacherProfile);
        }
        return toAjax(rows);
    }

    @RequiresPermissions("system:user:edit")
    @PutMapping("/users/{userId}/password/default")
    public AjaxResult resetDefaultPassword(@PathVariable Long userId) {
        SysUser check = new SysUser();
        check.setUserId(userId);
        userService.checkUserAllowed(check);
        userService.checkUserDataScope(userId);
        SysUser user = userService.selectUserById(userId);
        if (user == null) {
            return error("用户不存在");
        }
        String resetPwd = resolveInitPasswordOrGenerate();
        int rows = userService.resetUserPwd(user.getUserName(), SecurityUtils.encryptPassword(resetPwd));
        if (rows > 0) {
            tokenService.revokeAllUserTokens(userId);
            return AjaxResult.success("密码已重置（临时密码仅本次返回）", Map.of("tempPassword", resetPwd));
        }
        return toAjax(rows);
    }

    @RequiresPermissions("system:user:edit")
    @PutMapping("/users/{userId}/status/{status}")
    public AjaxResult updateStatus(@PathVariable Long userId, @PathVariable String status) {
        SysUser user = new SysUser();
        user.setUserId(userId);
        userService.checkUserAllowed(user);
        userService.checkUserDataScope(userId);
        // 智问旧接口 1 表示启用、0 表示禁用；若依正好相反。
        user.setStatus("1".equals(status) ? "0" : "1");
        SysUser existing = userService.selectUserById(userId);
        if (existing != null) user.setUserType(existing.getUserType());
        int rows = userService.updateUserStatus(user);
        if (rows > 0) {
            invalidateUserCaches(userId);
            if ("1".equals(user.getStatus())) {
                tokenService.revokeAllUserTokens(userId);
            }
            syncTeacherProfile(user, Map.of());
        }
        return toAjax(rows);
    }

    @RequiresLogin
    @PutMapping("/students")
    public AjaxResult updateStudent(@RequestBody Map<String, Object> body) {
        // 严禁 Mass Assignment：仅白名单拷贝学员个人资料字段，绝不允许修改 userName/userType/password/status/roleIds
        Map<String, Object> source = body == null ? Map.of() : body;
        SysUser user = new SysUser();
        user.setUserId(SecurityUtils.getUserId());
        user.setUpdateBy(SecurityUtils.getUsername());
        user.setNickName(text(source, "nickName", text(source, "nickname", text(source, "name", null))));
        user.setAvatar(text(source, "avatar", text(source, "icon", null)));
        user.setPhonenumber(text(source, "phonenumber", text(source, "phone", text(source, "cellPhone", null))));
        user.setEmail(text(source, "email", null));
        user.setSex(text(source, "sex", valueString(source.get("gender"))));
        user.setRemark(text(source, "remark", null));
        if (StringUtils.isNotEmpty(user.getPhonenumber()) && !userService.checkPhoneUnique(user)) {
            return error("修改个人信息失败，手机号码已存在");
        }
        if (StringUtils.isNotEmpty(user.getEmail()) && !userService.checkEmailUnique(user)) {
            return error("修改个人信息失败，邮箱账号已存在");
        }
        int rows = userService.updateUserProfile(user);
        if (rows > 0 && user.getUserId() != null) {
            invalidateUserCaches(user.getUserId());
        }
        return toAjax(rows);
    }

    @RequiresLogin
    @PutMapping("/students/password")
    public AjaxResult updatePassword(@RequestBody Map<String, Object> body) {
        Map<String, Object> source = body == null ? Map.of() : body;
        Long targetUserId = longValue(source.get("userId"), longValue(source.get("id"), null));
        Long currentUserId = SecurityUtils.getUserId();
        if (targetUserId != null && !Objects.equals(targetUserId, currentUserId)) {
            if (!SecurityUtils.isAdmin(currentUserId) && !AuthUtil.hasPermi("system:user:edit")) {
                return error("无权修改其他用户的密码");
            }
            SysUser check = new SysUser();
            check.setUserId(targetUserId);
            userService.checkUserAllowed(check);
            userService.checkUserDataScope(targetUserId);
        } else {
            targetUserId = currentUserId;
        }
        SysUser user = targetUserId == null ? null : userService.selectUserById(targetUserId);
        if (user == null) {
            return error("目标用户不存在");
        }
        String oldPassword = text(source, "oldPassword", null);
        // 修改本人密码时无条件强制校验旧密码非空且匹配
        if (Objects.equals(targetUserId, currentUserId)) {
            if (StringUtils.isEmpty(oldPassword) || !SecurityUtils.matchesPassword(oldPassword, user.getPassword())) {
                return error("修改密码失败，旧密码错误或未填写");
            }
        }
        String password = text(source, "newPassword", text(source, "password", null));
        if (password == null || password.length() < 6) {
            return error("新密码长度不能少于6位");
        }
        if (SecurityUtils.matchesPassword(password, user.getPassword())) {
            return error("新密码不能与旧密码相同");
        }
        int rows = userService.resetUserPwd(user.getUserName(), SecurityUtils.encryptPassword(password));
        if (rows > 0) {
            tokenService.revokeAllUserTokens(targetUserId);
        }
        return toAjax(rows);
    }

    @RequiresLogin
    @PostMapping({"/students/cancelAccount", "/users/cancelAccount"})
    public AjaxResult cancelAccount(@RequestBody(required = false) Map<String, Object> body) {
        Long currentUserId = SecurityUtils.getUserId();
        if (currentUserId == null) {
            return error("未获取到当前登录用户信息");
        }
        if (SecurityUtils.isAdmin(currentUserId) || Long.valueOf(1L).equals(currentUserId)) {
            return error("系统管理员账户（admin）受平台底层安全保护，严禁注销！");
        }
        SysUser user = userService.selectUserById(currentUserId);
        if (user == null) {
            return error("当前用户不存在或已注销");
        }
        if ("admin".equalsIgnoreCase(user.getUserName()) || "00".equals(user.getUserType()) || user.isAdmin()) {
            return error("系统管理员账户受平台底层安全保护，严禁注销！");
        }
        String password = text(body, "password", null);
        if (StringUtils.isEmpty(password)) {
            return error("请输入当前账号登录密码进行安全验证");
        }
        if (!SecurityUtils.matchesPassword(password, user.getPassword())) {
            return error("密码核验失败，旧密码错误，无法注销");
        }
        int rows = userService.deleteUserById(currentUserId);
        if (rows > 0) {
            if ("02".equals(user.getUserType())) {
                deleteTeacherProfile(currentUserId);
            }
            try {
                tokenService.revokeAllUserTokens(currentUserId);
                String token = SecurityUtils.getToken();
                if (StringUtils.isNotEmpty(token)) {
                    AuthUtil.logoutByToken(token);
                }
            } catch (Exception ex) {
                logger.warn("注销后清理Token异常，userId={}", currentUserId, ex);
            }
            return success("账号已成功注销");
        }
        return error("注销失败，请稍后重试");
    }

    @RequiresLogin
    @GetMapping("/users/checkCellphone")
    public AjaxResult checkCellphone(@RequestParam(required = false) String cellPhone,
            @RequestParam(required = false) String phone,
            @RequestParam(required = false) String phonenumber) {
        SysUser user = new SysUser();
        user.setPhonenumber(firstNonBlank(cellPhone, phone, phonenumber));
        return success(userService.checkPhoneUnique(user));
    }

    @RequiresLogin
    @PostMapping("/users/checkPasswd")
    public AjaxResult checkPasswordPost(@RequestBody(required = false) Map<String, String> body,
            @RequestParam(required = false) String oldPassword) {
        String pwd = body != null && body.containsKey("oldPassword") ? body.get("oldPassword") : oldPassword;
        return doCheckPassword(pwd);
    }

    @RequiresLogin
    @GetMapping("/users/checkPasswd/{oldPassword}")
    public AjaxResult checkPassword(@PathVariable String oldPassword) {
        return doCheckPassword(oldPassword);
    }

    private AjaxResult doCheckPassword(String oldPassword) {
        Long currentUserId = SecurityUtils.getUserId();
        SysUser currentUser = currentUserId == null ? null : userService.selectUserById(currentUserId);
        if (currentUser == null || currentUser.getPassword() == null) {
            return error("当前登录用户不存在");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("right", oldPassword != null
                && SecurityUtils.matchesPassword(oldPassword, currentUser.getPassword()));
        return success(result);
    }

    @RequiresPermissions("system:role:list")
    @GetMapping("/roles")
    public AjaxResult roles() {
        return success(roleService.selectRoleAll());
    }

    @SuppressWarnings("unchecked")
    private TableDataInfo parseCachedTable(Object raw) {
        if (raw == null) return null;
        if (raw instanceof TableDataInfo t) return t;
        if (raw instanceof String str && !str.isBlank()) {
            try {
                return com.alibaba.fastjson2.JSON.parseObject(str, TableDataInfo.class);
            } catch (Exception ignored) {}
        }
        if (raw instanceof Map<?, ?> m) {
            TableDataInfo t = new TableDataInfo();
            t.setCode(m.containsKey("code") && m.get("code") instanceof Number n ? n.intValue() : 200);
            t.setMsg(m.containsKey("msg") && m.get("msg") != null ? m.get("msg").toString() : "查询成功");
            t.setTotal(m.containsKey("total") && m.get("total") instanceof Number n ? n.longValue() : 0L);
            if (m.get("rows") instanceof List<?> r) {
                t.setRows((List<Map<String, Object>>) (List<?>) r);
            }
            return t;
        }
        return null;
    }

    private TableDataInfo table(List<SysUser> users) {
        if (users == null || users.isEmpty()) {
            TableDataInfo result = new TableDataInfo();
            result.setCode(200);
            result.setMsg("查询成功");
            result.setRows(List.of());
            result.setTotal(0);
            return result;
        }
        List<SysRole> allRoles = roleService.selectRoleAll();
        Map<Long, SysRole> roleById = allRoles == null ? Map.of() : allRoles.stream()
                .filter(r -> r != null && r.getRoleId() != null)
                .collect(Collectors.toMap(SysRole::getRoleId, java.util.function.Function.identity(), (a, b) -> a));

        List<Map<String, Object>> rows = users.stream().map(u -> toView(u, roleById)).toList();
        TableDataInfo result = new TableDataInfo();
        result.setCode(200);
        result.setMsg("查询成功");
        result.setRows(rows);
        result.setTotal(new PageInfo<>(users).getTotal());
        return result;
    }

    private Map<String, Object> toView(SysUser user) {
        return toView(user, null);
    }

    private Map<String, Object> toView(SysUser user, Map<Long, SysRole> preloadedRoles) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", user.getUserId());
        view.put("userId", user.getUserId());
        view.put("username", user.getUserName());
        view.put("userName", user.getUserName());
        view.put("nickname", user.getNickName());
        view.put("nickName", user.getNickName());
        view.put("name", user.getNickName());
        view.put("avatar", user.getAvatar());
        view.put("icon", user.getAvatar());
        view.put("phone", user.getPhonenumber());
        view.put("phonenumber", user.getPhonenumber());
        view.put("email", user.getEmail());
        view.put("sex", user.getSex());
        view.put("gender", parseInt(user.getSex()));
        view.put("status", user.getStatus());
        view.put("enabled", "0".equals(user.getStatus()) ? 1 : 0);
        view.put("createTime", user.getCreateTime());
        view.put("remark", user.getRemark());
        view.put("userType", user.getUserType());
        view.put("type", legacyType(user.getUserType()));
        Map<String, Object> teacher = teacherProfile(user.getUserType(), user.getUserId());
        if (teacher != null) {
            putIfPresent(view, "avatar", teacher.get("avatar"));
            putIfPresent(view, "icon", teacher.get("avatar"));
            putIfPresent(view, "title", teacher.get("title"));
            putIfPresent(view, "job", teacher.get("title"));
            putIfPresent(view, "introduction", teacher.get("introduction"));
            putIfPresent(view, "intro", teacher.get("introduction"));
            putIfPresent(view, "specialty", teacher.get("specialty"));
            view.put("courses", teacher.getOrDefault("courses", 0));
            view.put("courseCount", teacher.getOrDefault("courseCount", 0));
            view.put("students", teacher.getOrDefault("students", 0));
            view.put("studentCount", teacher.getOrDefault("studentCount", 0));
            view.put("rating", teacher.getOrDefault("rating", 0));
        }
        List<SysRole> roles = user.getRoles();
        // selectRolesByUserId 返回的是“全部角色 + flag”，不能直接把全部角色
        // 当作用户已分配角色，否则列表会把每个用户都显示成拥有所有角色，
        // 同时 roleIds 也会因为未完成映射而变成 null。
        boolean completeRoleMapping = roles != null && !roles.isEmpty() && roles.stream()
                .allMatch(role -> role != null && role.getRoleId() != null);
        if (!completeRoleMapping && user.getUserId() != null) {
            List<Long> assignedRoleIds = roleService.selectRoleListByUserId(user.getUserId());
            if (preloadedRoles != null) {
                roles = assignedRoleIds == null ? List.of() : assignedRoleIds.stream()
                        .map(preloadedRoles::get)
                        .filter(Objects::nonNull)
                        .toList();
            } else {
                List<SysRole> allRoles = roleService.selectRoleAll();
                roles = allRoles == null || assignedRoleIds == null ? List.of() : allRoles.stream()
                        .filter(role -> role != null && assignedRoleIds.contains(role.getRoleId()))
                        .toList();
            }
        }
        view.put("roles", roles == null ? List.of() : roles.stream().map(SysRole::getRoleKey).toList());
        view.put("roleIds", roles == null ? List.of() : roles.stream().map(SysRole::getRoleId).toList());
        return view;
    }

    private Map<String, Object> teacherProfile(String userType, Long userId) {
        if (!"02".equals(userType) || userId == null) return null;
        String cacheKey = "edu:teacher:profile:basic:" + userId;
        if (redisService != null) {
            try {
                Map<String, Object> cached = redisService.getCacheObject(cacheKey);
                if (cached != null && !cached.isEmpty()) {
                    return cached;
                }
            } catch (Exception ignored) {}
        }
        try {
            AjaxResult result = teacherProfileService.getByUserId(userId, SecurityConstants.INNER);
            Object data = result == null ? null : result.get(AjaxResult.DATA_TAG);
            Map<String, Object> profile = (result != null && result.isSuccess() && data instanceof Map<?, ?> map) ? castMap(map) : null;
            if (profile != null && redisService != null) {
                try {
                    redisService.setCacheObject(cacheKey, profile, 300L, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ignored) {}
            }
            return profile;
        } catch (Exception ex) {
            logger.warn("读取教师扩展资料失败，userId={}", userId, ex);
            return null;
        }
    }

    private void syncTeacherProfile(SysUser user, Map<String, Object> body) {
        if (user == null || user.getUserId() == null || !"02".equals(user.getUserType())) return;
        Map<String, Object> source = body == null ? Map.of() : body;
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("userId", user.getUserId());
        profile.put("teacherName", firstNonBlank(text(source, "nickname", null),
                text(source, "nickName", null), user.getNickName()));
        profile.put("avatarUrl", firstNonBlank(text(source, "avatar", null),
                text(source, "icon", null), text(source, "photo", null), user.getAvatar()));
        profile.put("title", firstNonBlank(text(source, "title", null), text(source, "job", null)));
        profile.put("introduction", firstNonBlank(text(source, "introduction", null),
                text(source, "intro", null)));
        profile.put("specialty", text(source, "specialty", text(source, "expertise", null)));
        profile.put("status", "0".equals(user.getStatus()) || user.getStatus() == null ? 1 : 0);
        profile.put("legacyId", String.valueOf(user.getUserId()));
        try {
            AjaxResult result = teacherProfileService.save(profile, SecurityConstants.INNER);
            if (result == null || !result.isSuccess()) {
                logger.warn("同步教师扩展资料失败，userId={}，msg={}", user.getUserId(),
                        result == null ? "empty response" : result.get(AjaxResult.MSG_TAG));
            }
        } catch (Exception ex) {
            // 教师扩展资料是用户主数据的补充，教育服务短暂不可用时不回滚账号操作。
            logger.warn("同步教师扩展资料异常，userId={}", user.getUserId(), ex);
        }
    }

    private void deleteTeacherProfile(Long userId) {
        try {
            teacherProfileService.deleteByUserId(userId, SecurityConstants.INNER);
        } catch (Exception ex) {
            logger.warn("删除教师扩展资料异常，userId={}", userId, ex);
        }
    }

    private void putIfPresent(Map<String, Object> target, String key, Object value) {
        if (value != null && !(value instanceof String text && text.isBlank())) target.put(key, value);
    }

    private Map<String, Object> castMap(Map<?, ?> source) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> result.put(String.valueOf(key), value));
        return result;
    }

    private SysUser fromBody(Map<String, Object> body) {
        Map<String, Object> source = body == null ? Map.of() : body;
        SysUser user = new SysUser();
        user.setUserId(longValue(source.get("userId"), longValue(source.get("id"), null)));
        user.setUserName(text(source, "userName", text(source, "username", null)));
        user.setNickName(text(source, "nickName", text(source, "nickname", text(source, "name", null))));
        user.setAvatar(text(source, "avatar", text(source, "icon", null)));
        user.setPhonenumber(text(source, "phonenumber", text(source, "phone", text(source, "cellPhone", null))));
        user.setEmail(text(source, "email", null));
        user.setSex(text(source, "sex", valueString(source.get("gender"))));
        user.setPassword(text(source, "password", null));
        user.setRemark(text(source, "remark", null));
        // 智问旧接口使用 1=启用、0=禁用；若依 sys_user 使用 0=正常、1=停用。
        String legacyStatus = valueString(source.get("status"));
        user.setStatus("1".equals(legacyStatus) ? "0" : "0".equals(legacyStatus) ? "1" : legacyStatus);
        user.setUserType(legacyUserType(text(source, "type", null)));
        if (source.containsKey("roleIds")) {
            user.setRoleIds(longArray(source.get("roleIds")));
        } else if (source.containsKey("roleId")) {
            user.setRoleIds(longArray(source.get("roleId")));
        }
        return user;
    }

    private boolean hasRoleAssignment(Map<String, Object> body) {
        return body != null && (body.containsKey("roleIds") || body.containsKey("roleId"));
    }

    private Long[] longArray(Object value) {
        if (value == null) return new Long[0];
        if (value instanceof List<?> list) {
            return list.stream().map(item -> longValue(item, null))
                    .filter(item -> item != null).toArray(Long[]::new);
        }
        Long item = longValue(value, null);
        return item == null ? new Long[0] : new Long[]{item};
    }

    private void applyLegacyType(SysUser query, String type) {
        String userType = legacyUserType(type);
        if (userType != null) {
            query.setUserType(userType);
        }
        normalizeLegacyStatus(query);
    }

    /** 智问端 1/0 表示启用/禁用，若依字段 0/1 表示正常/停用。 */
    private void normalizeLegacyStatus(SysUser query) {
        if ("1".equals(query.getStatus())) {
            query.setStatus("0");
        } else if ("0".equals(query.getStatus())) {
            query.setStatus("1");
        }
    }

    private String legacyUserType(String type) {
        if (type == null || type.isBlank()) return null;
        return switch (type.trim().toLowerCase()) {
            case "admin", "00" -> "00";
            case "student", "01" -> "01";
            case "teacher", "02" -> "02";
            case "employee", "staff", "03" -> "03";
            default -> type.trim();
        };
    }

    private String legacyType(String type) {
        return switch (type == null ? "00" : type) {
            case "01" -> "student";
            case "02" -> "teacher";
            case "03" -> "employee";
            default -> "admin";
        };
    }

    private String text(Map<String, Object> source, String key, String fallback) {
        return text(source.get(key), fallback);
    }

    private String text(Object value, String fallback) {
        String text = value == null ? null : String.valueOf(value).trim();
        return text == null || text.isEmpty() ? fallback : text;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private Long longValue(Object value, Long fallback) {
        try {
            return value == null ? fallback : Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private Long parseLong(String value) {
        return longValue(value, null);
    }

    private Integer parseInt(String value) {
        try {
            return value == null ? null : Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String valueString(Object value) {
        return value == null ? null : String.valueOf(value);
    }
}
