package com.zhiwen.monolith.config;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 单体内置网关放行白名单配置（与 zhiwen-gateway-dev.yml security.ignore.whites 保持 100% 协议一致）。
 */
@ConfigurationProperties(prefix = "security.ignore")
public class MonolithIgnoreWhiteProperties {

    private List<String> whites = new ArrayList<>();

    public List<String> getWhites() {
        return whites;
    }

    public void setWhites(List<String> whites) {
        this.whites = whites;
    }
}
