package com.zhiwen.common.core.utils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import com.zhiwen.common.core.constant.SecurityConstants;
import com.zhiwen.common.core.constant.TokenConstants;
import com.zhiwen.common.core.text.Convert;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;

/**
 * Jwt工具类（强密钥校验，移除弱旧密钥回退，全部 Claims 读取防空）
 *
 * @author zhiwen
 */
public class JwtUtils
{
    public static volatile String secret = resolveSecret();

    private static String resolveSecret()
    {
        String configured = System.getenv(TokenConstants.SECRET_ENV);
        if (configured == null || configured.isBlank())
        {
            configured = System.getProperty(TokenConstants.SECRET_ENV);
        }
        return (configured != null && configured.trim().getBytes(StandardCharsets.UTF_8).length >= 32)
                ? configured.trim()
                : null;
    }

    private static String requireSecret()
    {
        String s = secret;
        if (s == null || s.isBlank())
        {
            s = resolveSecret();
            secret = s;
        }
        if (s == null || s.getBytes(StandardCharsets.UTF_8).length < 32)
        {
            throw new IllegalStateException("未配置安全的 " + TokenConstants.SECRET_ENV + " 环境变量（至少 32 字节）");
        }
        return s;
    }

    /**
     * 从数据声明生成令牌
     *
     * @param claims 数据声明
     * @return 令牌
     */
    public static String createToken(Map<String, Object> claims)
    {
        return Jwts.builder()
                .setClaims(claims)
                .signWith(SignatureAlgorithm.HS512, requireSecret())
                .compact();
    }

    /**
     * 从令牌中获取数据声明
     *
     * @param token 令牌
     * @return 数据声明
     */
    public static Claims parseToken(String token)
    {
        if (token == null || token.trim().isEmpty() || "null".equalsIgnoreCase(token.trim()) || "undefined".equalsIgnoreCase(token.trim()))
        {
            return null;
        }
        try
        {
            return Jwts.parser().setSigningKey(requireSecret()).parseClaimsJws(token.trim()).getBody();
        }
        catch (IllegalStateException ex)
        {
            throw ex;
        }
        catch (Exception e)
        {
            return null;
        }
    }

    /**
     * 根据令牌获取用户标识
     */
    public static String getUserKey(String token)
    {
        return getValue(parseToken(token), SecurityConstants.USER_KEY);
    }

    /**
     * 根据身份信息获取用户标识
     */
    public static String getUserKey(Claims claims)
    {
        return getValue(claims, SecurityConstants.USER_KEY);
    }

    /**
     * 根据令牌获取用户ID
     */
    public static String getUserId(String token)
    {
        return getValue(parseToken(token), SecurityConstants.DETAILS_USER_ID);
    }

    /**
     * 根据身份信息获取用户ID
     */
    public static String getUserId(Claims claims)
    {
        return getValue(claims, SecurityConstants.DETAILS_USER_ID);
    }

    /**
     * 根据令牌获取用户名
     */
    public static String getUserName(String token)
    {
        return getValue(parseToken(token), SecurityConstants.DETAILS_USERNAME);
    }

    /**
     * 根据身份信息获取用户名
     */
    public static String getUserName(Claims claims)
    {
        return getValue(claims, SecurityConstants.DETAILS_USERNAME);
    }

    /**
     * 根据身份信息获取键值（claims 为空时安全返回空串）
     */
    public static String getValue(Claims claims, String key)
    {
        if (claims == null || key == null)
        {
            return "";
        }
        return Convert.toStr(claims.get(key), "");
    }
}
