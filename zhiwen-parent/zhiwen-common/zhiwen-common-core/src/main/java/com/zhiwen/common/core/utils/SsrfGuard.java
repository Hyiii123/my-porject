package com.zhiwen.common.core.utils;

import java.net.InetAddress;

/**
 * 统一 SSRF 防护校验器（拦截回环、内网网段与云元数据地址）
 */
public final class SsrfGuard {

    private SsrfGuard() {
    }

    public static boolean isPrivateOrInternalHost(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }
        String lower = host.trim().toLowerCase();
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")) {
            return true;
        }
        if ("100.100.200.200".equals(lower) || "169.254.169.254".equals(lower)) {
            return true;
        }
        try {
            InetAddress addr = InetAddress.getByName(lower);
            if (addr.isLoopbackAddress() || addr.isSiteLocalAddress()
                    || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()) {
                return true;
            }
            byte[] bytes = addr.getAddress();
            if (bytes.length == 4) {
                int b0 = bytes[0] & 0xFF;
                int b1 = bytes[1] & 0xFF;
                if (b0 == 10
                        || (b0 == 172 && b1 >= 16 && b1 <= 31)
                        || (b0 == 192 && b1 == 168)
                        || b0 == 127
                        || (b0 == 169 && b1 == 254)
                        || (b0 == 100 && b1 >= 64 && b1 <= 127)) {
                    return true;
                }
            }
        } catch (Exception ex) {
            return true;
        }
        return false;
    }
}
