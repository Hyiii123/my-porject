package com.zhiwen.common.core.utils;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * AI 客户端通用弹性治理组件（熔断器 + 公平并发限流信号量 + 有界 TTL LRU 缓存）
 */
public class AiResilienceExecutor {

    private record CacheItem(String content, long expireAt) {
    }

    private final long circuitBreakerDurationMs;
    private final long cacheTtlMs;
    private final AtomicLong circuitBreakerOpenUntil = new AtomicLong(0L);
    private final AtomicLong circuitTripCount = new AtomicLong(0L);
    private final AtomicLong cacheHitCount = new AtomicLong(0L);
    private final Semaphore concurrencyPermits;
    private final Map<String, CacheItem> cache;

    public AiResilienceExecutor(int maxConcurrentCalls, long circuitBreakerDurationMs,
                                int maxCacheSize, long cacheTtlMs) {
        this.circuitBreakerDurationMs = circuitBreakerDurationMs;
        this.cacheTtlMs = cacheTtlMs;
        this.concurrencyPermits = new Semaphore(maxConcurrentCalls, true);
        this.cache = Collections.synchronizedMap(
                new LinkedHashMap<>(128, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<String, CacheItem> eldest) {
                        return size() > maxCacheSize;
                    }
                }
        );
    }

    public boolean isCircuitOpen() {
        return System.currentTimeMillis() < circuitBreakerOpenUntil.get();
    }

    public void tripCircuit() {
        circuitBreakerOpenUntil.set(System.currentTimeMillis() + circuitBreakerDurationMs);
        circuitTripCount.incrementAndGet();
    }

    public void resetCircuit() {
        circuitBreakerOpenUntil.set(0L);
    }

    public long getCircuitTripCount() {
        return circuitTripCount.get();
    }

    public long getCacheHitCount() {
        return cacheHitCount.get();
    }

    public int getCacheSize() {
        return cache.size();
    }

    public int getAvailablePermits() {
        return concurrencyPermits.availablePermits();
    }

    public boolean tryAcquirePermit(long timeoutMs) throws InterruptedException {
        return concurrencyPermits.tryAcquire(timeoutMs, TimeUnit.MILLISECONDS);
    }

    public void releasePermit() {
        concurrencyPermits.release();
    }

    public String getCached(String key) {
        if (key == null) {
            return null;
        }
        CacheItem item = cache.get(key);
        if (item == null) {
            return null;
        }
        if (item.expireAt() > System.currentTimeMillis()) {
            cacheHitCount.incrementAndGet();
            return item.content();
        }
        cache.remove(key);
        return null;
    }

    public void putCache(String key, String value) {
        if (key == null || value == null || value.isBlank()) {
            return;
        }
        cache.put(key, new CacheItem(value, System.currentTimeMillis() + cacheTtlMs));
    }

    public static String normalizeBearerSecret(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().replaceFirst("^Bearer\\s+", "").trim();
        return normalized.isBlank() ? null : normalized;
    }
}
