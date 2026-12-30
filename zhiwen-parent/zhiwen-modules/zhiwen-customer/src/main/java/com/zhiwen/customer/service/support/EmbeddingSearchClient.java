package com.zhiwen.customer.service.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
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
 * 统一向量检索客户端（复用单一短超时 RestTemplate，消除重复的 FastEmbed/Qdrant /search HTTP 调用模板）
 */
@Slf4j
@Component
public class EmbeddingSearchClient {

    public record SearchHit(long id, String answer, double score) {
    }

    private final ObjectMapper objectMapper;
    private final RestTemplate fastRestTemplate;

    @Value("${zhiwen.embedding.enabled:true}")
    private boolean enabled = true;

    @Value("${zhiwen.embedding.search-url:http://zhiwen-embedding:8000/search}")
    private String searchUrl = "http://zhiwen-embedding:8000/search";

    public EmbeddingSearchClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(2000);
        this.fastRestTemplate = new RestTemplate(factory);
    }

    public SearchHit searchTopHit(String query, double minScore) {
        if (!enabled || !StringUtils.hasText(query) || query.trim().length() < 2) {
            return null;
        }
        try {
            String cleanQuery = query.trim();
            if (cleanQuery.length() > 500) {
                cleanQuery = cleanQuery.substring(0, 500);
            }
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(
                    Map.of("query", cleanQuery, "limit", 1), headers);

            ResponseEntity<String> response = fastRestTemplate.postForEntity(searchUrl, entity, String.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                JsonNode hits = objectMapper.readTree(response.getBody()).path("hits");
                if (hits.isArray() && !hits.isEmpty()) {
                    JsonNode top = hits.get(0);
                    double score = top.path("score").asDouble(0.0);
                    long id = top.path("id").asLong(0L);
                    String answer = top.path("answer").asText("");
                    if (score >= minScore && StringUtils.hasText(answer)) {
                        return new SearchHit(id, answer, score);
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("调用 Qdrant FastEmbed 语义检索异常: {}", ex.getMessage());
        }
        return null;
    }
}
