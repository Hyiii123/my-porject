package com.zhiwen.monolith.controller;

import com.zhiwen.common.core.web.domain.AjaxResult;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 2C2G 单体版健康探针与架构元信息端点（不挂 /__mod 前缀，直接对外可达）。
 */
@RestController
public class MonolithHealthController {

    @GetMapping("/health")
    public AjaxResult health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("status", "UP");
        data.put("edition", "monolith-2c2g");
        return AjaxResult.success(data);
    }

    @GetMapping("/monolith/info")
    public AjaxResult info() {
        MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
        long heapUsedMb = mem.getHeapMemoryUsage().getUsed() / (1024 * 1024);
        long heapMaxMb = mem.getHeapMemoryUsage().getMax() / (1024 * 1024);
        long nonHeapUsedMb = mem.getNonHeapMemoryUsage().getUsed() / (1024 * 1024);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("edition", "zhiwen-monolith-2c2g");
        data.put("modules", List.of("auth", "system", "education", "trade", "customer", "file", "agent", "in-process-mq"));
        data.put("heapUsedMb", heapUsedMb);
        data.put("heapMaxMb", heapMaxMb);
        data.put("nonHeapUsedMb", nonHeapUsedMb);
        return AjaxResult.success(data);
    }
}
