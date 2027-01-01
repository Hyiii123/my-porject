package com.zhiwen.common.core.utils;

import java.net.InetAddress;
import java.net.Inet6Address;

/**
 * 统一 SSRF 防护校验器（多记录 DNS 逐条校验，拦截回环、内网、ULA IPv6、多播与云元数据地址）
 */
public final class SsrfGuard {

    private SsrfGuard() {
    }

    public static boolean isPrivateOrInternalHost(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }
        String lower = host.trim().toLowerCase();
        if (lower.startsWith("[") && lower.endsWith("]")) {
            lower = lower.substring(1, lower.length() - 1);
        }
        if ("localhost".equals(lower) || lower.endsWith(".local") || lower.endsWith(".internal")
                || lower.endsWith(".localhost")) {
            return true;
        }
        if ("100.100.100.200".equals(lower) || "169.254.169.254".equals(lower) || "metadata.google.internal".equals(lower)) {
            return true;
        }
        try {
            InetAddress[] addrs = InetAddress.getAllByName(lower);
            if (addrs == null || addrs.length == 0) {
                return true;
            }
            for (InetAddress addr : addrs) {
                if (isBlockedAddress(addr)) {
                    return true;
                }
            }
        } catch (Exception ex) {
            return true;
        }
        return false;
    }

    private static boolean isBlockedAddress(InetAddress addr) {
        if (addr == null || addr.isLoopbackAddress() || addr.isSiteLocalAddress()
                || addr.isLinkLocalAddress() || addr.isAnyLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            if (b0 == 0
                    || b0 == 10
                    || (b0 == 100 && b1 >= 64 && b1 <= 127)
                    || b0 == 127
                    || (b0 == 169 && b1 == 254)
                    || (b0 == 172 && b1 >= 16 && b1 <= 31)
                    || (b0 == 192 && b1 == 168)
                    || b0 >= 224) {
                return true;
            }
        } else if (addr instanceof Inet6Address && bytes.length == 16) {
            int first = bytes[0] & 0xFF;
            // IPv6 ULA fc00::/7
            if ((first & 0xFE) == 0xFC) {
                return true;
            }
            // IPv4-mapped IPv6 ::ffff:a.b.c.d
            boolean v4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    v4Mapped = false;
                    break;
                }
            }
            if (v4Mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
                int b0 = bytes[12] & 0xFF;
                int b1 = bytes[13] & 0xFF;
                if (b0 == 0 || b0 == 10 || (b0 == 100 && b1 >= 64 && b1 <= 127)
                        || b0 == 127 || (b0 == 169 && b1 == 254)
                        || (b0 == 172 && b1 >= 16 && b1 <= 31)
                        || (b0 == 192 && b1 == 168) || b0 >= 224) {
                    return true;
                }
            }
        }
        return false;
    }
}
