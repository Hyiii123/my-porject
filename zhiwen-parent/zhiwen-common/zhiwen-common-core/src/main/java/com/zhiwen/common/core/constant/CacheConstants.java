package com.zhiwen.common.core.constant;

/**
 * 缓存常量信息
 *
 * @author zhiwen
 */
public class CacheConstants
{
    /**
     * 缓存有效期，默认720（分钟，12小时）
     */
    public final static long EXPIRATION = 720;

    /**
     * 7天免登录缓存有效期，10080（分钟，7天）
     */
    public final static long REMEMBER_ME_EXPIRATION = 10080;

    /**
     * 缓存刷新时间，默认120（分钟）
     */
    public final static long REFRESH_TIME = 120;

    /**
     * 7天免登录滑动续期窗口，1440（分钟，24小时）
     */
    public final static long REMEMBER_ME_REFRESH_TIME = 1440;

    /**
     * 密码最大错误次数
     */
    public final static int PASSWORD_MAX_RETRY_COUNT = 5;

    /**
     * 密码锁定时间，默认10（分钟）
     */
    public final static long PASSWORD_LOCK_TIME = 10;

    /**
     * 权限缓存前缀
     */
    public final static String LOGIN_TOKEN_KEY = "login_tokens:";

    /**
     * 用户活跃令牌索引集合前缀（user_tokens:{userId} -> Set<tokenKey>），用于封号/改密实时全端踢下线
     */
    public static final String USER_TOKENS_KEY = "user_tokens:";

    /**
     * 跨节点令牌即时驱逐 Redis Pub/Sub 频道
     */
    public static final String TOKEN_EVICT_CHANNEL = "auth:token:evict";

    /**
     * 验证码 redis key
     */
    public static final String CAPTCHA_CODE_KEY = "captcha_codes:";

    /**
     * 参数管理 cache key
     */
    public static final String SYS_CONFIG_KEY = "sys_config:";

    /**
     * 字典管理 cache key
     */
    public static final String SYS_DICT_KEY = "sys_dict:";

    /**
     * 登录账户密码错误次数 redis key
     */
    public static final String PWD_ERR_CNT_KEY = "pwd_err_cnt:";

    /**
     * 登录IP黑名单 cache key
     */
    public static final String SYS_LOGIN_BLACKIPLIST = SYS_CONFIG_KEY + "sys.login.blackIPList";
}
