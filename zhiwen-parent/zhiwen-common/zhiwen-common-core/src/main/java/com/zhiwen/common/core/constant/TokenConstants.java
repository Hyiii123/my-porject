package com.zhiwen.common.core.constant;

/**
 * Token的Key常量
 *
 * @author zhiwen
 */
public class TokenConstants
{
    /**
     * 令牌自定义标识
     */
    public static final String AUTHENTICATION = "Authorization";

    /**
     * 令牌前缀
     */
    public static final String PREFIX = "Bearer ";

    /**
     * 令牌秘钥环境变量名（禁止硬编码明文或弱旧密钥）
     */
    public static final String SECRET_ENV = "ZW_JWT_SECRET";

}
