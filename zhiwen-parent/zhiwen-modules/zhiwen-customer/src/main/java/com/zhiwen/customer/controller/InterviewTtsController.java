package com.zhiwen.customer.controller;

import com.zhiwen.common.core.exception.ServiceException;
import com.zhiwen.common.core.web.controller.BaseController;
import com.zhiwen.common.core.web.domain.AjaxResult;
import com.zhiwen.common.redis.service.RedisService;
import com.zhiwen.common.security.annotation.RequiresLogin;
import com.zhiwen.common.security.utils.SecurityUtils;
import com.zhiwen.customer.service.support.SherpaTtsClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * 模拟面试双角色 Sherpa-ONNX 语音合成与 90% 并发弹性分流控制器。
 * 提供：
 * - GET  /interview/tts/status            实时并发水位、队列位置与本地 WASM 离线包元信息
 * - POST /interview/tts/lease/acquire     申请原声并发租约（达到 90% 阈值返回 overloaded=true 触发前端三按钮弹窗）
 * - POST /interview/tts/lease/heartbeat   活跃租约保活
 * - POST /interview/tts/lease/release     释放租约/退出排队
 * - POST /interview/tts/synthesize        合成东雪莲/永雏塔菲 44.1kHz WAV 音频（带服务端缓存与限流）
 */
@RestController
@RequestMapping("/interview/tts")
public class InterviewTtsController extends BaseController {

    private final SherpaTtsClient ttsClient;

    @Autowired(required = false)
    private RedisService redisService;

    public InterviewTtsController(SherpaTtsClient ttsClient) {
        this.ttsClient = ttsClient;
    }

    @RequiresLogin
    @GetMapping("/health")
    public AjaxResult health() {
        return success(ttsClient.checkHealth());
    }

    @RequiresLogin
    @GetMapping("/status")
    public AjaxResult status(@RequestParam(required = false) Long sessionId) {
        Long uid = SecurityUtils.getUserId();
        return success(ttsClient.status(uid, sessionId));
    }

    @RequiresLogin
    @PostMapping("/lease/acquire")
    public AjaxResult acquireLease(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = SecurityUtils.getUserId();
        Long sessionId = parseLong(body != null ? body.get("sessionId") : null);
        String mode = body != null && body.get("mode") != null ? String.valueOf(body.get("mode")) : "normal";
        return success(ttsClient.acquireLease(uid, sessionId, mode));
    }

    @RequiresLogin
    @PostMapping("/lease/heartbeat")
    public AjaxResult heartbeatLease(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = SecurityUtils.getUserId();
        Long sessionId = parseLong(body != null ? body.get("sessionId") : null);
        return success(ttsClient.heartbeatLease(uid, sessionId));
    }

    @RequiresLogin
    @PostMapping("/lease/release")
    public AjaxResult releaseLease(@RequestBody(required = false) Map<String, Object> body) {
        Long uid = SecurityUtils.getUserId();
        Long sessionId = parseLong(body != null ? body.get("sessionId") : null);
        ttsClient.releaseLease(uid, sessionId);
        return success(Map.of("released", true));
    }

    @RequiresLogin
    @PostMapping("/synthesize")
    public ResponseEntity<?> synthesize(@RequestBody Map<String, Object> body) {
        Long uid = SecurityUtils.getUserId();
        if (redisService != null && uid != null && uid > 0) {
            long count = redisService.increment("cs:rate:tts:" + uid, 60L, TimeUnit.SECONDS);
            if (count > 45) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("code", 429);
                err.put("overloaded", true);
                err.put("msg", "语音合成请求过于频繁，请稍后重试或切换本地离线语音包");
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(err);
            }
        }
        Long sessionId = parseLong(body.get("sessionId"));
        String persona = body.get("persona") != null ? String.valueOf(body.get("persona")) : "";
        String text = body.get("text") != null ? String.valueOf(body.get("text")) : "";
        double speed = parseDouble(body.get("speed"), 1.0);

        try {
            SherpaTtsClient.TtsAudioResult res = ttsClient.synthesize(uid, sessionId, persona, text, speed);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.parseMediaType("audio/wav"));
            headers.setContentLength(res.wavBytes().length);
            headers.setCacheControl("private, max-age=3600");
            headers.set("X-TTS-Cache", res.cacheStatus());
            headers.set("X-TTS-Speaker-Id", String.valueOf(res.sid()));
            headers.set("X-TTS-Infer-Ms", res.inferMs());
            headers.set("X-TTS-Duration-Ms", res.durationMs());
            return new ResponseEntity<>(res.wavBytes(), headers, HttpStatus.OK);
        } catch (SherpaTtsClient.TtsOverloadedException toe) {
            Map<String, Object> err = new LinkedHashMap<>(toe.getStatusPayload());
            err.put("code", 429);
            err.put("overloaded", true);
            err.put("msg", toe.getMessage());
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(err);
        } catch (ServiceException se) {
            int code = se.getCode() != null && se.getCode() >= 400 && se.getCode() <= 599 ? se.getCode() : 500;
            return ResponseEntity.status(code)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("code", code, "msg", se.getMessage()));
        }
    }

    private Long parseLong(Object val) {
        if (val == null) {
            return null;
        }
        try {
            return Long.parseLong(String.valueOf(val).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private double parseDouble(Object val, double fallback) {
        if (val == null) {
            return fallback;
        }
        try {
            double d = Double.parseDouble(String.valueOf(val).trim());
            return Double.isFinite(d) ? d : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
