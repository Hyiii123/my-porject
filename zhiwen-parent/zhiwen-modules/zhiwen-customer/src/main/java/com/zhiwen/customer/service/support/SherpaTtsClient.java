package com.zhiwen.customer.service.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.redis.service.RedisService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * 智问学伴 Sherpa-ONNX 双角色语音合成客户端（东雪莲 sid=0 / 永雏塔菲 sid=1）。
 * 包含：
 * 1) 复用 zhiwen-embedding:8000/tts 的低内存零额外容器调用通道；
 * 2) 实时活跃面试会话租约池 + 90% 并发水位感知 + 候场排队序号估算；
 * 3) 本地 WASM 离线极简语音包元数据透出，支撑三层弹性分流弹窗。
 */
@Slf4j
@Component
public class SherpaTtsClient {

    private static final String REDIS_LEASES_KEY = "cs:tts:active_leases";
    private static final String REDIS_QUEUE_KEY = "cs:tts:wait_queue";

    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;
    private final RestTemplate healthRestTemplate;

    // 兜底内存租约与排队表（Redis 不可达或本地单测时使用）
    private final ConcurrentHashMap<String, Long> localLeases = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> localQueue = new ConcurrentHashMap<>();

    private final AtomicInteger inFlight = new AtomicInteger(0);
    private volatile Semaphore synthSemaphore;
    private volatile int cachedMaxConcurrent = -1;

    @Autowired(required = false)
    private RedisService redisService;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    @Value("${tts.service.url:http://zhiwen-embedding:8000}")
    private String ttsServiceUrl;

    @Value("${tts.enabled:true}")
    private boolean enabled;

    @Value("${tts.max-active-sessions:12}")
    private int maxActiveSessions;

    @Value("${tts.overload-threshold-percent:90}")
    private int overloadThresholdPercent;

    @Value("${tts.lease-ttl-seconds:90}")
    private int leaseTtlSeconds;

    @Value("${tts.max-concurrent-synth:2}")
    private int maxConcurrentSynth;

    @Value("${tts.model-version:dxl-taffy-v1-hybrid-fast}")
    private String modelVersion;

    @Value("${tts.local-pack-url:/tts-models/manifest.json}")
    private String localPackUrl;

    @Value("${tts.local-pack-size-bytes:95634579}")
    private long localPackSizeBytes;

    @Value("${tts.local-pack-sha256:475f5ed2b0dcd9082042161833c494d60fdf2154a4a1f5c65788f70f4dec8a17}")
    private String localPackSha256;

    @Value("${tts.local-pack-manifest-url:/tts-models/manifest.json}")
    private String localPackManifestUrl;

    public SherpaTtsClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory synthFactory = new SimpleClientHttpRequestFactory();
        synthFactory.setConnectTimeout(4000);
        synthFactory.setReadTimeout(45000);
        this.restTemplate = new RestTemplate(synthFactory);

        SimpleClientHttpRequestFactory healthFactory = new SimpleClientHttpRequestFactory();
        healthFactory.setConnectTimeout(2000);
        healthFactory.setReadTimeout(3000);
        this.healthRestTemplate = new RestTemplate(healthFactory);
    }

    public Map<String, Object> status(Long userId, Long sessionId) {
        long now = System.currentTimeMillis();
        pruneExpired(now);
        String member = leaseMember(userId, sessionId);
        int active = countActiveLeases();
        int maxSess = Math.max(1, maxActiveSessions);
        int threshold = Math.max(10, Math.min(100, overloadThresholdPercent));
        int loadPct = Math.min(100, (int) Math.round(active * 100.0 / maxSess));
        boolean hasLease = member != null && isLeaseActive(member, now);
        int qPos = member != null ? getQueuePosition(member) : 0;
        int qSize = countQueue();
        boolean serviceUp = enabled && checkHealth().getOrDefault("status", "down").equals("ok");
        boolean overloaded = !hasLease && (loadPct >= threshold || inFlight.get() >= maxSynthPermits());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", enabled);
        out.put("available", serviceUp);
        out.put("activeSessions", active);
        out.put("maxSessions", maxSess);
        out.put("loadPercent", loadPct);
        out.put("thresholdPercent", threshold);
        out.put("overloaded", overloaded);
        out.put("hasLease", hasLease);
        out.put("queuePosition", qPos);
        out.put("queueLength", qSize);
        out.put("estimatedWaitSec", estimateWaitSec(qPos > 0 ? qPos : qSize + 1));
        out.put("inFlight", inFlight.get());
        out.put("maxInFlight", maxSynthPermits());
        out.put("modelVersion", modelVersion);
        out.put("localPackUrl", localPackUrl);
        out.put("localPackManifestUrl", localPackManifestUrl);
        out.put("localPackSizeBytes", localPackSizeBytes);
        out.put("localPackSha256", localPackSha256);
        out.put("speakers", Map.of("dongxuelian", 0, "gentle_hr", 0, "taffy", 1));
        return out;
    }

    public Map<String, Object> acquireLease(Long userId, Long sessionId, String mode) {
        long now = System.currentTimeMillis();
        pruneExpired(now);
        String member = leaseMember(userId, sessionId);
        int maxSess = Math.max(1, maxActiveSessions);
        int threshold = Math.max(10, Math.min(100, overloadThresholdPercent));
        boolean waitMode = "wait".equalsIgnoreCase(mode);

        boolean alreadyHas = isLeaseActive(member, now);
        int active = countActiveLeases();
        int loadPct = Math.min(100, (int) Math.round(active * 100.0 / maxSess));

        boolean canGrant = alreadyHas || (loadPct < threshold && active < maxSess);
        if (!canGrant) {
            int qPos = waitMode ? enqueueWaiter(member, now) : countQueue() + 1;
            Map<String, Object> out = status(userId, sessionId);
            out.put("granted", false);
            out.put("overloaded", true);
            out.put("queuePosition", qPos);
            out.put("estimatedWaitSec", estimateWaitSec(qPos));
            return out;
        }

        upsertLease(member, now + leaseTtlSeconds * 1000L);
        removeWaiter(member);
        Map<String, Object> out = status(userId, sessionId);
        out.put("granted", true);
        out.put("overloaded", false);
        out.put("hasLease", true);
        out.put("queuePosition", 0);
        return out;
    }

    public Map<String, Object> heartbeatLease(Long userId, Long sessionId) {
        long now = System.currentTimeMillis();
        pruneExpired(now);
        String member = leaseMember(userId, sessionId);
        if (isLeaseActive(member, now)) {
            upsertLease(member, now + leaseTtlSeconds * 1000L);
        }
        return status(userId, sessionId);
    }

    public void releaseLease(Long userId, Long sessionId) {
        String member = leaseMember(userId, sessionId);
        removeLease(member);
        removeWaiter(member);
    }

    public static int resolveSid(String persona) {
        if (persona == null) {
            return -1;
        }
        String p = persona.trim().toLowerCase(Locale.ROOT);
        if ("taffy".equals(p) || "1".equals(p)) {
            return 1;
        }
        if ("dongxuelian".equals(p) || "gentle_hr".equals(p) || "0".equals(p)) {
            return 0;
        }
        return -1;
    }

    public TtsAudioResult synthesize(Long userId, Long sessionId, String persona, String text, double speed) {
        if (!enabled) {
            throw new ServiceException("云端语音合成功能当前未开启", 503);
        }
        int sid = resolveSid(persona);
        if (sid < 0) {
            throw new ServiceException("当前考官暂未配置云端原声，请使用基础自然语音", 400);
        }
        String cleanText = sanitizeText(text);
        if (cleanText.isEmpty()) {
            throw new ServiceException("合成文本不能为空", 400);
        }
        double clampedSpeed = Math.max(0.8, Math.min(1.3, speed));
        String member = leaseMember(userId, sessionId);
        long now = System.currentTimeMillis();
        pruneExpired(now);
        if (isLeaseActive(member, now)) {
            upsertLease(member, now + leaseTtlSeconds * 1000L);
        }

        Semaphore sem = semaphore();
        boolean acquired = false;
        try {
            acquired = sem.tryAcquire(6, TimeUnit.SECONDS);
            if (!acquired) {
                throw new TtsOverloadedException("当前语音合成排队较多，请稍候或下载本地极速语音包", status(userId, sessionId));
            }
            inFlight.incrementAndGet();
            String url = normalizeBaseUrl() + "/tts";
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("text", cleanText);
            payload.put("sid", sid);
            payload.put("speed", clampedSpeed);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<byte[]> resp = restTemplate.postForEntity(
                    url, new HttpEntity<>(objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8), headers),
                    byte[].class);
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null && resp.getBody().length > 44) {
                String cacheStatus = resp.getHeaders().getFirst("X-TTS-Cache");
                String inferMs = resp.getHeaders().getFirst("X-TTS-Infer-Ms");
                String durMs = resp.getHeaders().getFirst("X-TTS-Duration-Ms");
                return new TtsAudioResult(resp.getBody(), sid, cacheStatus != null ? cacheStatus : "MISS",
                        inferMs != null ? inferMs : "0", durMs != null ? durMs : "0");
            }
            throw new ServiceException("云端语音合成服务返回异常状态", 502);
        } catch (TtsOverloadedException toe) {
            throw toe;
        } catch (ServiceException se) {
            throw se;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new ServiceException("语音合成等待被中断", 503);
        } catch (Exception ex) {
            log.warn("调用 Sherpa-ONNX TTS 失败 sid={} textLen={}: {}", sid, cleanText.length(), ex.getMessage());
            throw new ServiceException("云端原声合成暂不可用，请重试或切换本地/基础语音", 503);
        } finally {
            if (acquired) {
                inFlight.decrementAndGet();
                sem.release();
            }
        }
    }

    public Map<String, Object> checkHealth() {
        String url = normalizeBaseUrl() + "/tts/health";
        try {
            ResponseEntity<String> resp = healthRestTemplate.getForEntity(url, String.class);
            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode root = objectMapper.readTree(resp.getBody());
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("status", root.path("enabled").asBoolean(false) && root.path("modelExists").asBoolean(false) ? "ok" : "disabled");
                out.put("loaded", root.path("loaded").asBoolean(false));
                out.put("modelFile", root.path("modelFile").asText(""));
                out.put("numSpeakers", root.path("numSpeakers").asInt(0));
                out.put("sampleRate", root.path("sampleRate").asInt(44100));
                out.put("cacheFiles", root.path("cacheFiles").asInt(0));
                return out;
            }
        } catch (Exception ex) {
            log.debug("探测 Sherpa-ONNX TTS 健康失败: {}", ex.getMessage());
        }
        return Map.of("status", "down", "loaded", false);
    }

    private String sanitizeText(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("[`*_#<>]+", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (s.length() > 360) {
            s = s.substring(0, 360);
        }
        return s;
    }

    private Semaphore semaphore() {
        int target = maxSynthPermits();
        if (synthSemaphore == null || cachedMaxConcurrent != target) {
            synchronized (this) {
                if (synthSemaphore == null || cachedMaxConcurrent != target) {
                    synthSemaphore = new Semaphore(target, true);
                    cachedMaxConcurrent = target;
                }
            }
        }
        return synthSemaphore;
    }

    private int maxSynthPermits() {
        return Math.max(1, Math.min(8, maxConcurrentSynth));
    }

    private int estimateWaitSec(int pos) {
        if (pos <= 0) {
            return 0;
        }
        return Math.min(180, Math.max(5, pos * 12));
    }

    private String leaseMember(Long userId, Long sessionId) {
        long u = userId != null ? userId : 0L;
        long s = sessionId != null ? sessionId : 0L;
        return u + ":" + s;
    }

    private boolean useRedis() {
        return stringRedisTemplate != null;
    }

    private void pruneExpired(long now) {
        if (useRedis()) {
            try {
                stringRedisTemplate.opsForZSet().removeRangeByScore(REDIS_LEASES_KEY, 0, now);
                stringRedisTemplate.opsForZSet().removeRangeByScore(REDIS_QUEUE_KEY, 0, now - 120_000L);
                return;
            } catch (Exception ex) {
                log.debug("Redis TTS prune fallback: {}", ex.getMessage());
            }
        }
        localLeases.entrySet().removeIf(e -> e.getValue() <= now);
        localQueue.entrySet().removeIf(e -> e.getValue() <= now - 120_000L);
    }

    private int countActiveLeases() {
        if (useRedis()) {
            try {
                Long n = stringRedisTemplate.opsForZSet().zCard(REDIS_LEASES_KEY);
                return n != null ? n.intValue() : 0;
            } catch (Exception ex) {
                log.debug("Redis TTS count fallback: {}", ex.getMessage());
            }
        }
        return localLeases.size();
    }

    private boolean isLeaseActive(String member, long now) {
        if (useRedis()) {
            try {
                Double score = stringRedisTemplate.opsForZSet().score(REDIS_LEASES_KEY, member);
                return score != null && score > now;
            } catch (Exception ex) {
                log.debug("Redis TTS score fallback: {}", ex.getMessage());
            }
        }
        Long exp = localLeases.get(member);
        return exp != null && exp > now;
    }

    private void upsertLease(String member, long expireAtMs) {
        if (useRedis()) {
            try {
                stringRedisTemplate.opsForZSet().add(REDIS_LEASES_KEY, member, expireAtMs);
                stringRedisTemplate.expire(REDIS_LEASES_KEY, Math.max(120, leaseTtlSeconds * 2), TimeUnit.SECONDS);
                return;
            } catch (Exception ex) {
                log.debug("Redis TTS upsert fallback: {}", ex.getMessage());
            }
        }
        localLeases.put(member, expireAtMs);
    }

    private void removeLease(String member) {
        if (useRedis()) {
            try {
                stringRedisTemplate.opsForZSet().remove(REDIS_LEASES_KEY, member);
            } catch (Exception ignored) {}
        }
        localLeases.remove(member);
    }

    private int enqueueWaiter(String member, long now) {
        if (useRedis()) {
            try {
                Double existing = stringRedisTemplate.opsForZSet().score(REDIS_QUEUE_KEY, member);
                if (existing == null) {
                    stringRedisTemplate.opsForZSet().add(REDIS_QUEUE_KEY, member, now);
                }
                stringRedisTemplate.expire(REDIS_QUEUE_KEY, 300, TimeUnit.SECONDS);
                Long rank = stringRedisTemplate.opsForZSet().rank(REDIS_QUEUE_KEY, member);
                return rank != null ? rank.intValue() + 1 : 1;
            } catch (Exception ex) {
                log.debug("Redis TTS queue fallback: {}", ex.getMessage());
            }
        }
        localQueue.putIfAbsent(member, now);
        long myTs = localQueue.getOrDefault(member, now);
        int pos = 1;
        for (Map.Entry<String, Long> e : localQueue.entrySet()) {
            if (!e.getKey().equals(member) && e.getValue() < myTs) {
                pos++;
            }
        }
        return pos;
    }

    private int getQueuePosition(String member) {
        if (useRedis()) {
            try {
                Long rank = stringRedisTemplate.opsForZSet().rank(REDIS_QUEUE_KEY, member);
                return rank != null ? rank.intValue() + 1 : 0;
            } catch (Exception ignored) {}
        }
        Long myTs = localQueue.get(member);
        if (myTs == null) {
            return 0;
        }
        int pos = 1;
        for (Map.Entry<String, Long> e : localQueue.entrySet()) {
            if (!e.getKey().equals(member) && e.getValue() < myTs) {
                pos++;
            }
        }
        return pos;
    }

    private int countQueue() {
        if (useRedis()) {
            try {
                Long n = stringRedisTemplate.opsForZSet().zCard(REDIS_QUEUE_KEY);
                return n != null ? n.intValue() : 0;
            } catch (Exception ignored) {}
        }
        return localQueue.size();
    }

    private void removeWaiter(String member) {
        if (useRedis()) {
            try {
                stringRedisTemplate.opsForZSet().remove(REDIS_QUEUE_KEY, member);
            } catch (Exception ignored) {}
        }
        localQueue.remove(member);
    }

    private String normalizeBaseUrl() {
        String base = StringUtils.hasText(ttsServiceUrl) ? ttsServiceUrl.trim() : "http://zhiwen-embedding:8000";
        return base.replaceAll("/+$", "");
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception ex) {
            return "";
        }
    }

    public record TtsAudioResult(byte[] wavBytes, int sid, String cacheStatus, String inferMs, String durationMs) {}

    public static class TtsOverloadedException extends RuntimeException {
        private final Map<String, Object> statusPayload;

        public TtsOverloadedException(String message, Map<String, Object> statusPayload) {
            super(message);
            this.statusPayload = statusPayload;
        }

        public Map<String, Object> getStatusPayload() {
            return statusPayload;
        }
    }
}
