package com.zhiwen.common.core.utils.crypto;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.StringUtils;

/**
 * 敏感信息 AES-256-GCM 认证加密与解密工具类。
 * 强制从环境变量 ZW_ENCRYPTION_KEY 派生密钥，严禁硬编码默认盐或回退全 0 弱密钥。
 */
public class AesCryptoUtil {

    private static final Logger log = LoggerFactory.getLogger(AesCryptoUtil.class);
    private static final String ALGORITHM = "AES";
    private static final String GCM_CIPHER_ALGORITHM = "AES/GCM/NoPadding";
    private static final String GCM_PREFIX = "v2:gcm:";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static volatile byte[] keyBytes;

    private AesCryptoUtil() {}

    private static byte[] requireKey() {
        byte[] current = keyBytes;
        if (current != null) {
            return current;
        }
        synchronized (AesCryptoUtil.class) {
            if (keyBytes != null) {
                return keyBytes;
            }
            String customKey = System.getenv("ZW_ENCRYPTION_KEY");
            if (!StringUtils.hasText(customKey)) {
                customKey = System.getProperty("ZW_ENCRYPTION_KEY");
            }
            if (!StringUtils.hasText(customKey) || customKey.trim().length() < 16) {
                throw new IllegalStateException("未配置安全的 ZW_ENCRYPTION_KEY 环境变量（至少 16 位随机字符）");
            }
            try {
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                keyBytes = sha.digest(customKey.trim().getBytes(StandardCharsets.UTF_8));
                return keyBytes;
            } catch (Exception ex) {
                throw new IllegalStateException("初始化 AES-GCM 密钥失败", ex);
            }
        }
    }

    /**
     * 使用 AES-256-GCM 加密明文字符串
     */
    public static String encrypt(String plainText) {
        if (!StringUtils.hasText(plainText)) {
            return plainText;
        }
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            SECURE_RANDOM.nextBytes(iv);
            SecretKeySpec secretKey = new SecretKeySpec(requireKey(), ALGORITHM);

            Cipher cipher = Cipher.getInstance(GCM_CIPHER_ALGORITHM);
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));

            byte[] combined = new byte[iv.length + encrypted.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(encrypted, 0, combined, iv.length, encrypted.length);

            return GCM_PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("AES-GCM 加密失败", e);
            throw new RuntimeException("密钥加密失败", e);
        }
    }

    /**
     * 解密 AES-256-GCM 密文字符串
     */
    public static String decrypt(String cipherText) {
        if (!StringUtils.hasText(cipherText)) {
            return cipherText;
        }
        String trimmed = cipherText.trim();
        if (!trimmed.startsWith(GCM_PREFIX)) {
            log.warn("拒绝解密非 AES-GCM 格式密文，请先迁移重加密");
            return null;
        }
        try {
            byte[] combined = Base64.getDecoder().decode(trimmed.substring(GCM_PREFIX.length()));
            if (combined.length <= GCM_IV_LENGTH + (GCM_TAG_BITS / 8)) {
                return null;
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);

            int cipherLen = combined.length - GCM_IV_LENGTH;
            byte[] encrypted = new byte[cipherLen];
            System.arraycopy(combined, GCM_IV_LENGTH, encrypted, 0, cipherLen);

            SecretKeySpec secretKey = new SecretKeySpec(requireKey(), ALGORITHM);
            Cipher cipher = Cipher.getInstance(GCM_CIPHER_ALGORITHM);
            cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(GCM_TAG_BITS, iv));

            byte[] decrypted = cipher.doFinal(encrypted);
            return new String(decrypted, StandardCharsets.UTF_8);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.warn("AES-GCM 解密失败，可能为密钥不匹配或密文被篡改: {}", e.getMessage());
            return null;
        }
    }
}
