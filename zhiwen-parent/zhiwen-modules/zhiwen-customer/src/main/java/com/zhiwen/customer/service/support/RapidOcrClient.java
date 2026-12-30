package com.zhiwen.customer.service.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwen.common.core.exception.ServiceException;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * RapidAI/RapidOCR（PP-OCRv4 mobile ONNX）客户端。
 * 复用同网络容器 zhiwen-embedding:8000 的 /ocr 与 /ocr/batch 接口。
 */
@Slf4j
@Component
public class RapidOcrClient {

    private final ObjectMapper objectMapper;
    private final RestTemplate restTemplate;

    @Value("${ocr.service.url:http://zhiwen-embedding:8000}")
    private String ocrServiceUrl;

    public RapidOcrClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(60000);
        this.restTemplate = new RestTemplate(factory);
    }

    public Map<String, Object> recognizeImage(byte[] imageBytes) {
        if (imageBytes == null || imageBytes.length == 0) {
            throw new ServiceException("OCR 图片内容为空");
        }
        String b64 = Base64.getEncoder().encodeToString(imageBytes);
        String url = normalizeBaseUrl() + "/ocr";
        Map<String, Object> payload = Map.of("imageBase64", b64);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> resp = restTemplate.postForEntity(url, new HttpEntity<>(payload, headers), String.class);
            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode root = objectMapper.readTree(resp.getBody());
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("engine", root.path("engine").asText("RapidAI/RapidOCR"));
                out.put("text", root.path("text").asText(""));
                out.put("lineCount", root.path("lineCount").asInt(0));
                out.put("elapsedMs", root.path("elapsedMs").asInt(0));
                List<Map<String, Object>> lines = new ArrayList<>();
                JsonNode arr = root.path("lines");
                if (arr.isArray()) {
                    for (JsonNode n : arr) {
                        Map<String, Object> line = new LinkedHashMap<>();
                        line.put("text", n.path("text").asText(""));
                        line.put("score", n.path("score").asDouble(0.0));
                        lines.add(line);
                    }
                }
                out.put("lines", lines);
                return out;
            }
            throw new ServiceException("RapidOCR 服务返回异常状态：" + resp.getStatusCode());
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            log.warn("调用 RapidOCR 失败 url={}: {}", url, ex.getMessage());
            throw new ServiceException("RapidOCR 识别服务暂不可用，请稍后重试");
        }
    }

    public String recognizeBatchPages(List<byte[]> pageImages) {
        if (pageImages == null || pageImages.isEmpty()) {
            return "";
        }
        List<String> b64List = pageImages.stream()
                .filter(b -> b != null && b.length > 0)
                .map(b -> Base64.getEncoder().encodeToString(b))
                .toList();
        if (b64List.isEmpty()) {
            return "";
        }
        String url = normalizeBaseUrl() + "/ocr/batch";
        Map<String, Object> payload = Map.of("imagesBase64", b64List);
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            ResponseEntity<String> resp = restTemplate.postForEntity(url, new HttpEntity<>(payload, headers), String.class);
            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode root = objectMapper.readTree(resp.getBody());
                return root.path("text").asText("");
            }
            throw new ServiceException("RapidOCR 批量识别异常：" + resp.getStatusCode());
        } catch (ServiceException se) {
            throw se;
        } catch (Exception ex) {
            log.warn("调用 RapidOCR 批量接口失败 url={}: {}", url, ex.getMessage());
            throw new ServiceException("RapidOCR 扫描件识别失败，请稍后重试或改用文字版文件");
        }
    }

    public Map<String, Object> health() {
        String url = normalizeBaseUrl() + "/health";
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(url, String.class);
            if (resp.getStatusCode().is2xxSuccessful() && StringUtils.hasText(resp.getBody())) {
                JsonNode root = objectMapper.readTree(resp.getBody());
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("status", root.path("status").asText("ok"));
                out.put("ocr", root.path("ocr").asText("RapidAI/RapidOCR"));
                out.put("ocrLoaded", root.path("ocrLoaded").asBoolean(false));
                return out;
            }
        } catch (Exception ex) {
            log.warn("探测 RapidOCR 健康状态失败: {}", ex.getMessage());
        }
        return Map.of("status", "down", "ocr", "RapidAI/RapidOCR", "ocrLoaded", false);
    }

    private String normalizeBaseUrl() {
        String base = StringUtils.hasText(ocrServiceUrl) ? ocrServiceUrl.trim() : "http://zhiwen-embedding:8000";
        return base.replaceAll("/+$", "");
    }
}
